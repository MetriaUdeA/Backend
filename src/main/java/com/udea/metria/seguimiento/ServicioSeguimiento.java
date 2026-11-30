package com.udea.metria.seguimiento;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.udea.metria.planeacion.PlaneadorRutas;
import com.udea.metria.planeacion.RedTransporte.EstacionSimulacion;
import com.udea.metria.seguimiento.Vehiculo.Sentido;

@Service
public class ServicioSeguimiento {
	private final PlaneadorRutas planeador;
	private final ProveedorPosicion proveedor;
	private final CalculadoraETA eta;
	private final Map<String, Viaje> viajes = new HashMap<>();

	public ServicioSeguimiento(PlaneadorRutas planeador, ProveedorPosicion proveedor, CalculadoraETA eta) {
		this.planeador = planeador;
		this.proveedor = proveedor;
		this.eta = eta;
	}

	public record Solicitud(PlaneadorRutas.LugarEntrada origen, PlaneadorRutas.LugarEntrada destino,
			String etiqueta, String claveRuta) {}
	public record EstadoViaje(String id, String estado, PlaneadorRutas.Opcion ruta, Vehiculo vehiculo,
			String linea, String estacionAbordaje, String estacionBajada, String nombreEstacionAbordaje,
			String nombreEstacionBajada, Integer minutosSiguienteParada,
			Integer minutosDestino, double minutosCaminataFinal, Instant actualizadoEn,
			Vehiculo.Posicion posicionUsuario, List<Vehiculo> vehiculos, String vehiculoAsignadoId,
			Integer minutosEspera, Integer segundosEspera) {}
	record Candidato(Vehiculo vehiculo, double fraccion, double espera) {}

	public synchronized EstadoViaje iniciar(Solicitud solicitud) {
		if (solicitud == null) throw new IllegalArgumentException("Solicitud inválida");
		var seleccion = planeador.seleccionar(new PlaneadorRutas.Solicitud(solicitud.origen(), solicitud.destino()),
				solicitud.etiqueta(), solicitud.claveRuta());
		var viaje = new Viaje(UUID.randomUUID().toString(), seleccion,
				"DIRECCION".equals(solicitud.origen().tipo()), "DIRECCION".equals(solicitud.destino().tipo()),
				posicionLugar(solicitud.origen()), posicionLugar(solicitud.destino()));
		EstadoViaje resultado = estado(viaje, proveedor.obtenerVehiculos());
		viajes.put(viaje.id, viaje);
		return resultado;
	}

	public synchronized EstadoViaje consultar(String id) {
		Viaje viaje = buscar(id);
		viaje.ultimoAcceso = Instant.now();
		return estado(viaje, proveedor.obtenerVehiculos());
	}

	public synchronized EstadoViaje confirmar(String id) {
		Viaje viaje = buscar(id);
		switch (viaje.estado) {
			case CAMINATA_INICIAL, TRANSBORDO -> {
				viaje.posicionUsuario = eta.posicionEstacion(viaje.tramo().inicio());
				viaje.estado = Viaje.Estado.ESPERANDO;
			}
			case CAMINATA_FINAL -> {
				viaje.posicionUsuario = viaje.posicionDestino;
				viaje.estado = Viaje.Estado.COMPLETADO;
			}
			default -> throw new IllegalStateException("No hay confirmación pendiente");
		}
		viaje.ultimoAcceso = Instant.now();
		return estado(viaje, proveedor.obtenerVehiculos());
	}

	public synchronized void finalizar(String id) {
		if (viajes.remove(id) == null) throw new java.util.NoSuchElementException();
	}

	private Viaje buscar(String id) {
		Viaje viaje = viajes.get(id);
		if (viaje == null) throw new java.util.NoSuchElementException();
		return viaje;
	}

	private Vehiculo.Posicion posicionLugar(PlaneadorRutas.LugarEntrada lugar) {
		if ("ESTACION".equals(lugar.tipo())) return eta.posicionEstacion(lugar.id());
		return new Vehiculo.Posicion(lugar.latitud(), lugar.longitud());
	}

	@Scheduled(fixedRate = 5000, initialDelay = 5000)
	public synchronized void actualizarViajes() {
		viajes.values().removeIf(v -> Duration.between(v.ultimoAcceso, Instant.now()).toHours() >= 1);
		if (viajes.isEmpty()) return;
		var instantanea = proveedor.obtenerVehiculos();
		for (Viaje viaje : viajes.values()) estado(viaje, instantanea);
	}

	private EstadoViaje estado(Viaje viaje, ProveedorPosicion.Instantanea instantanea) {
		var tramo = viaje.tramo();
		List<EstacionSimulacion> estaciones = eta.estaciones(tramo.linea());
		int inicio = eta.indice(estaciones, tramo.inicio());
		int fin = eta.indice(estaciones, tramo.fin());
		int direccion = fin > inicio ? 1 : -1;
		Vehiculo asignado = instantanea.vehiculos().stream()
				.filter(v -> v.id().equals(viaje.vehiculoId)).findFirst().orElse(null);
		if (viaje.estado == Viaje.Estado.ESPERANDO && asignado == null) {
			String linea = tramo.linea();
			List<Vehiculo> flota = instantanea.vehiculos().stream().filter(v -> v.linea().equals(linea)).toList();
			List<Double> fracciones = eta.fracciones(linea, flota);
			Candidato candidato = java.util.stream.IntStream.range(0, flota.size())
					.mapToObj(i -> candidato(flota.get(i), estaciones, inicio, direccion, fracciones.get(i)))
					.filter(c -> Double.isFinite(c.espera()))
					.min(Comparator.comparingDouble(Candidato::espera).thenComparing(c -> c.vehiculo().id()))
					.orElse(null);
			if (candidato != null) {
				asignado = candidato.vehiculo();
				viaje.vehiculoId = asignado.id();
			}
		}
		if ((viaje.estado == Viaje.Estado.ESPERANDO || viaje.estado == Viaje.Estado.EN_VEHICULO)
				&& asignado == null) viaje.vehiculoId = null;
		double fraccion = asignado == null ? 0 : eta.fraccion(asignado);
		if (asignado != null && viaje.estado == Viaje.Estado.ESPERANDO
				&& puedeAbordar(asignado, estaciones, inicio, direccion, fraccion)) {
			viaje.estado = Viaje.Estado.EN_VEHICULO;
		}
		if (asignado != null && viaje.estado == Viaje.Estado.EN_VEHICULO) {
			viaje.posicionUsuario = asignado.posicion();
			double signo = Math.signum(estaciones.getLast().fraccion() - estaciones.getFirst().fraccion()) * direccion;
			if ((fraccion - estaciones.get(fin).fraccion()) * signo >= -1e-8) {
				viaje.posicionUsuario = eta.posicionEstacion(tramo.fin());
				viaje.vehiculoId = null;
				asignado = null;
				if (viaje.indice + 1 < viaje.tramos.size()) {
					viaje.indice++;
					viaje.estado = Viaje.Estado.TRANSBORDO;
					tramo = viaje.tramo();
				} else viaje.estado = viaje.destinoDireccion ? Viaje.Estado.CAMINATA_FINAL : Viaje.Estado.COMPLETADO;
			}
		}
		Integer siguiente = null;
		Integer destino = null;
		Integer esperaMinutos = null;
		Integer esperaSegundos = null;
		if (viaje.estado == Viaje.Estado.EN_VEHICULO && asignado != null) {
			int proxima = eta.indice(estaciones, asignado.siguienteEstacion().id());
			siguiente = minutos(eta.segundos(estaciones, fraccion, proxima, direccion, asignado.segundosParadaRestantes()));
			destino = minutos(eta.segundos(estaciones, fraccion, fin, direccion, asignado.segundosParadaRestantes())
					+ restante(viaje, viaje.indice + 1));
		} else if (viaje.estado == Viaje.Estado.ESPERANDO && asignado != null) {
			double espera = candidato(asignado, estaciones, inicio, direccion, fraccion).espera();
			esperaMinutos = minutos(espera);
			esperaSegundos = Double.isFinite(espera) ? (int) Math.ceil(Math.max(0, espera)) : null;
			destino = minutos(espera + ReglasOperacion.segundosParada(tramo.linea()) + eta.viajeEntre(estaciones, inicio, fin)
					+ restante(viaje, viaje.indice + 1));
		} else if (viaje.estado == Viaje.Estado.TRANSBORDO) {
			destino = minutos(restante(viaje, viaje.indice));
		} else if (viaje.estado == Viaje.Estado.CAMINATA_FINAL) {
			destino = minutos(viaje.caminataFinalMin * 60);
		} else if (viaje.estado == Viaje.Estado.COMPLETADO) destino = 0;
		var estacionesTramo = eta.estaciones(tramo.linea());
		String nombreInicio = estacionesTramo.get(eta.indice(estacionesTramo, tramo.inicio())).nombre();
		String nombreFin = estacionesTramo.get(eta.indice(estacionesTramo, tramo.fin())).nombre();
		return new EstadoViaje(viaje.id, viaje.estado.name(), viaje.ruta,
				viaje.estado == Viaje.Estado.EN_VEHICULO ? asignado : null, tramo.linea(),
				tramo.inicio(), tramo.fin(), nombreInicio, nombreFin, siguiente, destino,
				viaje.caminataFinalMin, instantanea.actualizadoEn(), viaje.posicionUsuario,
				instantanea.vehiculos().stream().filter(v -> v.linea().equals(viaje.tramo().linea())).toList(),
				viaje.vehiculoId, esperaMinutos, esperaSegundos);
	}

	Candidato candidato(Vehiculo v, List<EstacionSimulacion> estaciones, int inicio, int direccion, double fraccion) {
		double fraccionInicial = fraccion;
		int sentido = v.sentido() == Sentido.IDA ? 1 : -1;
		if (puedeAbordar(v, estaciones, inicio, direccion, fraccion)) return new Candidato(v, fraccion, 0);
		int siguiente = eta.indice(estaciones, v.siguienteEstacion().id());
		double segundos = v.segundosParadaRestantes();
		double velocidad = Math.abs(estaciones.getLast().fraccion() - estaciones.getFirst().fraccion())
				/ (estaciones.getFirst().duracionMin() * 60);
		// Un vehículo detenido en terminal ya señala como próxima estación la del regreso.
		if (v.segundosParadaRestantes() > 0) {
			boolean enPrimera = siguiente == 1 && Math.abs(fraccion - estaciones.getFirst().fraccion()) < 1e-8;
			boolean enUltima = siguiente == estaciones.size() - 2
					&& Math.abs(fraccion - estaciones.getLast().fraccion()) < 1e-8;
			if (enPrimera || enUltima) sentido = -sentido;
		}
		for (int i = 0; i < estaciones.size() * 3; i++) {
			double meta = estaciones.get(siguiente).fraccion();
			segundos += Math.abs(meta - fraccion) / velocidad;
			fraccion = meta;
			boolean terminal = siguiente == 0 || siguiente == estaciones.size() - 1;
			if (siguiente == inicio && (sentido == direccion || (terminal && sentido == -direccion)))
				return new Candidato(v, fraccionInicial, segundos);
			segundos += ReglasOperacion.segundosParada(v.linea());
			if (terminal) sentido = -sentido;
			siguiente += sentido;
		}
		return new Candidato(v, fraccionInicial, Double.POSITIVE_INFINITY);
	}

	private boolean puedeAbordar(Vehiculo v, List<EstacionSimulacion> estaciones, int inicio,
			int direccion, double fraccion) {
		if (Math.abs(fraccion - estaciones.get(inicio).fraccion()) >= 1e-8) return false;
		int sentido = v.sentido() == Sentido.IDA ? 1 : -1;
		boolean terminal = inicio == 0 || inicio == estaciones.size() - 1;
		return sentido == direccion || (terminal && v.segundosParadaRestantes() > 0 && sentido == -direccion);
	}

	private double restante(Viaje viaje, int desde) {
		double segundos = viaje.caminataFinalMin * 60;
		for (int i = desde; i < viaje.tramos.size(); i++) {
			var tramo = viaje.tramos.get(i);
			var estaciones = eta.estaciones(tramo.linea());
			segundos += 240 + eta.viajeEntre(estaciones, eta.indice(estaciones, tramo.inicio()),
					eta.indice(estaciones, tramo.fin()));
		}
		return segundos;
	}

	private static Integer minutos(double segundos) {
		return Double.isFinite(segundos) ? (int) Math.ceil(Math.max(0, segundos) / 60) : null;
	}
}
