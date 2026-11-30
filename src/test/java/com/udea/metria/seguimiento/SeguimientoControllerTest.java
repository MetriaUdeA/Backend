package com.udea.metria.seguimiento;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SeguimientoControllerTest {
	@Test
	void dosConsultasDelMismoCicloDevuelvenLaMismaInstantanea() throws Exception {
		ProveedorPosicion proveedor = mock(ProveedorPosicion.class);
		var actual = new ProveedorPosicion.Instantanea(Instant.parse("2026-01-01T00:00:00Z"), List.of(
				new Vehiculo("A-ida", "A", new Vehiculo.Posicion(6.2, -75.5), Vehiculo.Sentido.IDA,
						new Vehiculo.Estacion("metro-1", "Acevedo"), 0)));
		when(proveedor.obtenerVehiculos()).thenReturn(actual);
		var mvc = MockMvcBuilders.standaloneSetup(new SeguimientoController(proveedor, mock(ServicioSeguimiento.class))).build();
		for (int i = 0; i < 2; i++) {
			mvc.perform(get("/api/seguimiento/vehiculos"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.actualizadoEn").value("2026-01-01T00:00:00Z"))
					.andExpect(jsonPath("$.vehiculos[0].id").value("A-ida"))
					.andExpect(jsonPath("$.vehiculos[0].sentido").value("IDA"))
					.andExpect(jsonPath("$.vehiculos[0].posicion.longitud").value(-75.5));
		}
		verify(proveedor, times(2)).obtenerVehiculos();
	}
}
