package com.udea.metria.seguimiento;

import java.time.Instant;
import java.util.List;

public interface ProveedorPosicion {
	Instantanea obtenerVehiculos();

	default Instantanea obtenerVehiculosDeLinea(String linea) {
		Instantanea actual = obtenerVehiculos();
		return new Instantanea(actual.actualizadoEn(), actual.vehiculos().stream()
				.filter(vehiculo -> vehiculo.linea().equals(linea)).toList());
	}

	record Instantanea(Instant actualizadoEn, List<Vehiculo> vehiculos) {
		public Instantanea {
			vehiculos = List.copyOf(vehiculos);
		}
	}
}
