package com.udea.metria.seguimiento;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.udea.metria.planeacion.PlaneadorRutas;
import com.udea.metria.planeacion.RedTransporte;
import com.udea.metria.planeacion.RedTransporte.EstacionSimulacion;
import com.udea.metria.planeacion.SegmentoRuta;

class ServicioSeguimientoTest {
	private final PlaneadorRutas planeador = mock(PlaneadorRutas.class);
	private final ProveedorPosicion proveedor = mock(ProveedorPosicion.class);
	private final RedTransporte red = mock(RedTransporte.class);
	private final ServicioSeguimiento servicio = new ServicioSeguimiento(planeador, proveedor, new CalculadoraETA(red));
	private final PlaneadorRutas.LugarEntrada origen = new PlaneadorRutas.LugarEntrada("ESTACION", "a1", null, null);
	private final PlaneadorRutas.LugarEntrada destino = new PlaneadorRutas.LugarEntrada("ESTACION", "b2", null, null);
	private final ServicioSeguimiento.Solicitud solicitud = new ServicioSeguimiento.Solicitud(origen, destino, "MAS_RAPIDA", "a".repeat(64));

	private void preparar() {
		var opcion = new PlaneadorRutas.Opcion(List.of("MAS_RAPIDA"), 10, 1, null, "COP", List.of(), List.of(), List.of(), "", "", "a".repeat(64));
		when(planeador.seleccionar(any(), anyString(), anyString())).thenReturn(new PlaneadorRutas.Seleccion(opcion, List.of(
				new SegmentoRuta("A", "a1", "a2", 1), new SegmentoRuta("A", "a2", "a3", 1),
				new SegmentoRuta("B", "b1", "b2", 1)), 0));
		when(red.estacionesSimulacion()).thenReturn(List.of(
				new EstacionSimulacion("A", 1, "a0", "Cero", 100, 0),
				new EstacionSimulacion("A", 1, "a1", "Uno", 100, .25),
				new EstacionSimulacion("A", 1, "a2", "Dos", 100, .5),
				new EstacionSimulacion("A", 1, "a3", "Tres", 100, .75),
				new EstacionSimulacion("B", 1, "b1", "Cuatro", 100, 0),
				new EstacionSimulacion("B", 1, "b2", "Cinco", 100, 1)));
		when(red.fraccionSimulada(anyString(), anyDouble(), anyDouble())).thenAnswer(i -> i.getArgument(2));
		when(red.fraccionesSimuladas(anyString(), anyList())).thenAnswer(i ->
				((List<RedTransporte.CoordenadaSimulacion>) i.getArgument(1)).stream()
						.map(RedTransporte.CoordenadaSimulacion::longitud).toList());
		when(red.estacionAcceso(anyString())).thenAnswer(i -> java.util.Optional.of(
				new RedTransporte.Acceso(i.getArgument(0), "Estación", "A", 6,
						switch ((String) i.getArgument(0)) {
							case "a1" -> .25; case "a2" -> .5; case "a3" -> .75; case "b2" -> 1; default -> 0;
						}, 0)));
	}

	private Vehiculo vehiculo(String id, String linea, double fraccion, Vehiculo.Sentido sentido, String siguiente, int parada) {
		return new Vehiculo(id, linea, new Vehiculo.Posicion(6, fraccion), sentido,
				new Vehiculo.Estacion(siguiente, siguiente), parada);
	}

	private void instantanea(Vehiculo... vehiculos) {
		when(proveedor.obtenerVehiculos()).thenReturn(new ProveedorPosicion.Instantanea(Instant.parse("2026-01-01T00:00:00Z"), List.of(vehiculos)));
	}

	@Test
	void asignaElProximoVehiculoAbordaTransbordaYCompleta() {
		preparar();
		instantanea(vehiculo("lejos", "A", 0, Vehiculo.Sentido.IDA, "a1", 0),
				vehiculo("cerca", "A", .2, Vehiculo.Sentido.IDA, "a1", 0),
				vehiculo("paso", "A", .3, Vehiculo.Sentido.IDA, "a2", 0));
		var inicial = servicio.iniciar(solicitud);
		assertEquals("ESPERANDO", inicial.estado());
		assertNull(inicial.vehiculo());
		assertEquals(.25, inicial.posicionUsuario().longitud(), 1e-9);
		assertEquals(3, inicial.vehiculos().size());
		assertEquals("cerca", inicial.vehiculoAsignadoId());
		assertEquals(1, inicial.minutosEspera());
		assertEquals(4, inicial.segundosEspera());
		assertNotNull(inicial.minutosDestino());
		instantanea(vehiculo("cerca", "A", .25, Vehiculo.Sentido.IDA, "a2", 170));
		var abordado = servicio.consultar(inicial.id());
		assertEquals("EN_VEHICULO", abordado.estado());
		assertEquals("cerca", abordado.vehiculo().id());
		assertEquals(abordado.vehiculo().posicion(), abordado.posicionUsuario());
		assertTrue(abordado.minutosSiguienteParada() > 0);
		instantanea(vehiculo("cerca", "A", .75, Vehiculo.Sentido.IDA, "a2", 170));
		var transbordo = servicio.consultar(inicial.id());
		assertEquals("TRANSBORDO", transbordo.estado());
		assertNull(transbordo.vehiculo());
		assertEquals(.75, transbordo.posicionUsuario().longitud(), 1e-9);
		assertTrue(transbordo.vehiculos().isEmpty());
		assertEquals("B", transbordo.linea());
		instantanea(vehiculo("b", "B", 0, Vehiculo.Sentido.IDA, "b2", 0));
		var segundoTramo = servicio.confirmar(inicial.id());
		assertEquals("EN_VEHICULO", segundoTramo.estado());
		assertEquals(0, segundoTramo.posicionUsuario().longitud(), 1e-9);
		instantanea(vehiculo("b", "B", 1, Vehiculo.Sentido.IDA, "b1", 180));
		assertEquals("COMPLETADO", servicio.consultar(inicial.id()).estado());
		assertThrows(IllegalStateException.class, () -> servicio.confirmar(inicial.id()));
		servicio.finalizar(inicial.id());
		assertThrows(java.util.NoSuchElementException.class, () -> servicio.consultar(inicial.id()));
	}

	@Test
	void origenYDestinoDireccionRequierenConfirmacion() {
		preparar();
		var dir = new PlaneadorRutas.LugarEntrada("DIRECCION", null, 6.2, -75.5);
		instantanea();
		var viaje = servicio.iniciar(new ServicioSeguimiento.Solicitud(dir, dir, "MAS_RAPIDA", "a".repeat(64)));
		assertEquals("CAMINATA_INICIAL", viaje.estado());
		assertEquals(-75.5, viaje.posicionUsuario().longitud());
		var espera = servicio.confirmar(viaje.id());
		assertEquals("ESPERANDO", espera.estado());
		assertEquals(.25, espera.posicionUsuario().longitud(), 1e-9);
		assertNull(servicio.consultar(viaje.id()).minutosDestino());
		instantanea(vehiculo("a", "A", .25, Vehiculo.Sentido.IDA, "a2", 180));
		assertEquals("EN_VEHICULO", servicio.consultar(viaje.id()).estado());
		instantanea(vehiculo("a", "A", .75, Vehiculo.Sentido.IDA, "a2", 180));
		assertEquals("TRANSBORDO", servicio.consultar(viaje.id()).estado());
		instantanea(vehiculo("b", "B", 0, Vehiculo.Sentido.IDA, "b2", 0));
		assertEquals("EN_VEHICULO", servicio.confirmar(viaje.id()).estado());
		instantanea(vehiculo("b", "B", 1, Vehiculo.Sentido.IDA, "b1", 180));
		var caminata = servicio.consultar(viaje.id());
		assertEquals("CAMINATA_FINAL", caminata.estado());
		assertEquals(1, caminata.posicionUsuario().longitud(), 1e-9);
		var finalizado = servicio.confirmar(viaje.id());
		assertEquals("COMPLETADO", finalizado.estado());
		assertEquals(-75.5, finalizado.posicionUsuario().longitud(), 1e-9);
	}

	@Test
	void esperaElRetornoDelVehiculoQueYaPasoYEstimaParadas() {
		preparar();
		instantanea(vehiculo("paso", "A", .3, Vehiculo.Sentido.IDA, "a2", 0),
				vehiculo("inverso", "A", 0, Vehiculo.Sentido.VUELTA, "a0", 0));
		var viaje = servicio.iniciar(solicitud);
		assertEquals("ESPERANDO", viaje.estado());
		assertNotNull(viaje.minutosDestino());
		instantanea(vehiculo("inverso", "A", .25, Vehiculo.Sentido.VUELTA, "a0", 180));
		assertEquals("ESPERANDO", servicio.consultar(viaje.id()).estado());
		CalculadoraETA eta = new CalculadoraETA(red);
		var estaciones = eta.estaciones("A");
		assertEquals(80, eta.segundos(estaciones, .25, 2, 1, 60), 1e-8);
		assertEquals(100, eta.viajeEntre(estaciones, 1, 3), 1e-8);
		var cables = estaciones.stream().map(e -> new EstacionSimulacion("K", e.duracionMin(),
				e.id(), e.nombre(), e.longitudMetros(), e.fraccion())).toList();
		assertEquals(50, eta.viajeEntre(cables, 1, 3), 1e-8);
	}

	@Test
	void asignaYDetectaAbordajeDeCabinaConInstantaneasCadaCincoSegundos() {
		preparar();
		var opcion = new PlaneadorRutas.Opcion(List.of("MAS_RAPIDA"), 1, 0, null, "COP",
				List.of(), List.of(), List.of(), "", "", "a".repeat(64));
		when(planeador.seleccionar(any(), anyString(), anyString())).thenReturn(
				new PlaneadorRutas.Seleccion(opcion, List.of(new SegmentoRuta("K", "a1", "a2", 1)), 0));
		when(red.estacionesSimulacion()).thenReturn(List.of(
				new EstacionSimulacion("K", 1, "a0", "Cero", 100, 0),
				new EstacionSimulacion("K", 1, "a1", "Uno", 100, .25),
				new EstacionSimulacion("K", 1, "a2", "Dos", 100, .5)));
		instantanea(vehiculo("cabina", "K", .21, Vehiculo.Sentido.IDA, "a1", 0));
		var espera = servicio.iniciar(solicitud);
		assertEquals("ESPERANDO", espera.estado());
		assertTrue(espera.segundosEspera() <= 5);
		instantanea(vehiculo("cabina", "K", .25, Vehiculo.Sentido.IDA, "a2", 8));
		var abordado = servicio.consultar(espera.id());
		assertEquals("EN_VEHICULO", abordado.estado());
		assertNull(abordado.segundosEspera());
		assertEquals("cabina", abordado.vehiculoAsignadoId());
	}
}
