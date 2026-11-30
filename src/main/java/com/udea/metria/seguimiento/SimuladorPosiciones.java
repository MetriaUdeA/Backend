package com.udea.metria.seguimiento;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.udea.metria.planeacion.RedTransporte;
import com.udea.metria.planeacion.RedTransporte.EstacionSimulacion;
import com.udea.metria.seguimiento.Vehiculo.Sentido;

@Service
public class SimuladorPosiciones implements ProveedorPosicion {
	static final int INTERVALO_SEGUNDOS = 5;
	private final RedTransporte red;
	private List<Estado> estados = List.of();
	private volatile Instantanea instantanea;

	public SimuladorPosiciones(RedTransporte red) {
		this.red = red;
	}

	@EventListener(ApplicationReadyEvent.class)
	public synchronized void iniciar() {
		if (instantanea != null) return;
		Map<String, List<EstacionSimulacion>> lineas = new LinkedHashMap<>();
		for (EstacionSimulacion estacion : red.estacionesSimulacion()) {
			lineas.computeIfAbsent(estacion.linea(), clave -> new ArrayList<>()).add(estacion);
		}
		if (lineas.isEmpty()) throw new IllegalStateException("La red no contiene líneas para simular");
		List<Estado> iniciales = new ArrayList<>();
		for (var entrada : lineas.entrySet()) {
			List<EstacionSimulacion> estaciones = List.copyOf(entrada.getValue());
			validar(estaciones);
			double ciclo = ReglasOperacion.duracionCiclo(entrada.getKey(),
					estaciones.getFirst().duracionMin(), estaciones.size());
			int cantidad = ReglasOperacion.cantidadVehiculos(entrada.getKey(),
					estaciones.getFirst().duracionMin(), estaciones.size());
			for (int i = 0; i < cantidad; i++) {
				Estado estado = new Estado(entrada.getKey() + "-" + (i + 1), estaciones, 0, 1);
				estado.avanzar(i * ciclo / cantidad);
				iniciales.add(estado);
			}
		}
		publicar(iniciales);
	}

	private static void validar(List<EstacionSimulacion> estaciones) {
		if (estaciones.size() < 2 || estaciones.getFirst().duracionMin() <= 0
				|| estaciones.getFirst().longitudMetros() <= 0) {
			throw new IllegalStateException("Línea sin recorrido válido");
		}
		double signo = Math.signum(estaciones.getLast().fraccion() - estaciones.getFirst().fraccion());
		for (int i = 1; i < estaciones.size(); i++) {
			if (signo == 0 || signo * (estaciones.get(i).fraccion() - estaciones.get(i - 1).fraccion()) <= 0) {
				throw new IllegalStateException("Estaciones fuera de orden en línea " + estaciones.getFirst().linea());
			}
		}
	}

	@Scheduled(fixedRate = 5000, initialDelay = 5000)
	public synchronized void avanzar() {
		if (instantanea == null) return;
		List<Estado> nuevos = estados.stream().map(Estado::new).toList();
		for (Estado estado : nuevos) estado.avanzar(INTERVALO_SEGUNDOS);
		publicar(nuevos);
	}

	private void publicar(List<Estado> nuevos) {
		List<Vehiculo> vehiculos = new ArrayList<>();
		var puntos = red.posicionesSimuladas(nuevos.stream()
				.map(e -> new RedTransporte.PuntoSimulacion(e.linea(), e.fraccion)).toList());
		if (puntos.size() != nuevos.size()) throw new IllegalStateException("Faltan posiciones de vehículos");
		for (int i = 0; i < nuevos.size(); i++) {
			Estado estado = nuevos.get(i);
			var punto = puntos.get(i);
			int proxima = estado.proxima();
			var estacion = estado.estaciones.get(proxima);
			vehiculos.add(new Vehiculo(estado.id, estado.linea(),
					new Vehiculo.Posicion(punto.latitud(), punto.longitud()),
					estado.direccion == 1 ? Sentido.IDA : Sentido.VUELTA,
					new Vehiculo.Estacion(estacion.id(), estacion.nombre()), (int) Math.ceil(estado.parada)));
		}
		Instantanea nueva = new Instantanea(Instant.now(), vehiculos);
		estados = nuevos;
		instantanea = nueva;
	}

	@Override
	public Instantanea obtenerVehiculos() {
		Instantanea actual = instantanea;
		if (actual == null) throw new IllegalStateException("Simulación aún no disponible");
		return actual;
	}

	static class Estado {
		final String id;
		final List<EstacionSimulacion> estaciones;
		final double velocidadFraccionSegundo;
		int indice;
		int direccion;
		double fraccion;
		double parada;

		Estado(String id, List<EstacionSimulacion> estaciones, int indice, int direccion) {
			this.id = id;
			this.estaciones = estaciones;
			this.indice = indice;
			this.direccion = direccion;
			this.fraccion = estaciones.get(indice).fraccion();
			this.velocidadFraccionSegundo = Math.abs(estaciones.getLast().fraccion()
					- estaciones.getFirst().fraccion()) / (estaciones.getFirst().duracionMin() * 60);
		}

		Estado(Estado anterior) {
			this(anterior.id, anterior.estaciones, anterior.indice, anterior.direccion);
			this.fraccion = anterior.fraccion;
			this.parada = anterior.parada;
		}

		String linea() { return estaciones.getFirst().linea(); }

		int proxima() {
			int siguiente = indice + direccion;
			return siguiente < 0 || siguiente >= estaciones.size() ? indice - direccion : siguiente;
		}

		void avanzar(double segundos) {
			while (segundos > 1e-9) {
				if (parada > 0) {
					double transcurrido = Math.min(segundos, parada);
					parada -= transcurrido;
					segundos -= transcurrido;
					if (parada > 1e-9) break;
					parada = 0;
					if (indice + direccion < 0 || indice + direccion >= estaciones.size()) direccion = -direccion;
					continue;
				}
				int destino = proxima();
				double meta = estaciones.get(destino).fraccion();
				double tiempo = Math.abs(meta - fraccion) / velocidadFraccionSegundo;
				if (tiempo > segundos) {
					fraccion += Math.signum(meta - fraccion) * velocidadFraccionSegundo * segundos;
					break;
				}
				fraccion = meta;
				indice = destino;
				parada = ReglasOperacion.segundosParada(linea());
				segundos -= tiempo;
			}
		}
	}
}
