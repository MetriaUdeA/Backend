package com.udea.metria.seguimiento;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.udea.metria.planeacion.RedTransporte;
import com.udea.metria.planeacion.RedTransporte.CoordenadaSimulacion;
import com.udea.metria.planeacion.RedTransporte.EstacionSimulacion;

class SimuladorPosicionesTest {
	private final List<EstacionSimulacion> estaciones = List.of(
			new EstacionSimulacion("A", 1, "1", "Primera", 1000, 0.2),
			new EstacionSimulacion("A", 1, "2", "Central", 1000, 0.5),
			new EstacionSimulacion("A", 1, "3", "Última", 1000, 0.8));

	@Test
	void iniciaAmbosSentidosYPublicaInstantaneaCompartida() {
		RedTransporte red = mock(RedTransporte.class);
		when(red.estacionesSimulacion()).thenReturn(estaciones);
		when(red.posicionesSimuladas(anyList())).thenAnswer(i ->
				((List<RedTransporte.PuntoSimulacion>) i.getArgument(0)).stream()
						.map(p -> new CoordenadaSimulacion(6, p.fraccion())).toList());
		SimuladorPosiciones simulador = new SimuladorPosiciones(red);
		simulador.iniciar();
		var inicial = simulador.obtenerVehiculos();
		assertEquals(3, inicial.vehiculos().size());
		assertEquals(0.2, inicial.vehiculos().getFirst().posicion().longitud(), 1e-9);
		assertEquals(Vehiculo.Sentido.VUELTA, inicial.vehiculos().getLast().sentido());
		assertSame(inicial, simulador.obtenerVehiculos());
		assertEquals(inicial, simulador.obtenerVehiculosDeLinea("A"));
		assertTrue(simulador.obtenerVehiculosDeLinea("X").vehiculos().isEmpty());
		simulador.avanzar();
		assertEquals(0.25, simulador.obtenerVehiculos().vehiculos().getFirst().posicion().longitud(), 1e-9);
		assertEquals(0.2, inicial.vehiculos().getFirst().posicion().longitud(), 1e-9);
	}

	@Test
	void paraEnCadaEstacionYRevierteSoloTrasLaParadaTerminal() {
		var estado = new SimuladorPosiciones.Estado("A-ida", estaciones, 0, 1);
		estado.avanzar(30);
		assertEquals(0.5, estado.fraccion, 1e-9);
		assertEquals(60, estado.parada, 1e-9);
		estado.avanzar(59);
		assertEquals(0.5, estado.fraccion, 1e-9);
		estado.avanzar(1);
		estado.avanzar(30);
		assertEquals(0.8, estado.fraccion, 1e-9);
		assertEquals(1, estado.direccion);
		estado.avanzar(60);
		assertEquals(-1, estado.direccion);
		estado.avanzar(5);
		assertEquals(0.75, estado.fraccion, 1e-9);
	}

	@Test
	void conservaTiempoFraccionarioAlLlegarYNoPublicaSiFallaPostgis() {
		var estado = new SimuladorPosiciones.Estado("A-ida", estaciones, 0, 1);
		estado.avanzar(31.5);
		assertEquals(58.5, estado.parada, 1e-9);
		RedTransporte red = mock(RedTransporte.class);
		when(red.estacionesSimulacion()).thenReturn(estaciones);
		when(red.posicionesSimuladas(anyList())).thenAnswer(i ->
				((List<RedTransporte.PuntoSimulacion>) i.getArgument(0)).stream()
						.map(p -> new CoordenadaSimulacion(6, p.fraccion())).toList());
		SimuladorPosiciones simulador = new SimuladorPosiciones(red);
		simulador.iniciar();
		var inicial = simulador.obtenerVehiculos();
		when(red.posicionesSimuladas(anyList())).thenThrow(new IllegalStateException("fallo"));
		assertThrows(IllegalStateException.class, simulador::avanzar);
		assertSame(inicial, simulador.obtenerVehiculos());
		doAnswer(i -> ((List<RedTransporte.PuntoSimulacion>) i.getArgument(0)).stream()
				.map(p -> new CoordenadaSimulacion(6, p.fraccion())).toList())
				.when(red).posicionesSimuladas(anyList());
		simulador.avanzar();
		assertEquals(0.25, simulador.obtenerVehiculos().vehiculos().getFirst().posicion().longitud(), 1e-9);
	}

	@Test
	void rechazaRedVaciaYEstacionesDesordenadas() {
		RedTransporte red = mock(RedTransporte.class);
		assertThrows(IllegalStateException.class, new SimuladorPosiciones(red)::iniciar);
		when(red.estacionesSimulacion()).thenReturn(List.of(estaciones.get(0), estaciones.get(2), estaciones.get(1)));
		assertThrows(IllegalStateException.class, new SimuladorPosiciones(red)::iniciar);
	}

	@Test
	void metrocablePermaneceDiezSegundosInclusoEnTerminal() {
		var cables = estaciones.stream().map(e -> new EstacionSimulacion("K", e.duracionMin(),
				e.id(), e.nombre(), e.longitudMetros(), e.fraccion())).toList();
		var estado = new SimuladorPosiciones.Estado("K-1", cables, 0, 1);
		estado.avanzar(30);
		assertEquals(10, estado.parada, 1e-9);
		estado.avanzar(10 + 30);
		assertEquals(10, estado.parada, 1e-9);
		estado.avanzar(9);
		assertEquals(1, estado.direccion);
		estado.avanzar(1);
		assertEquals(-1, estado.direccion);
	}
}
