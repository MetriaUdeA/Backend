package com.udea.metria.seguimiento;

import java.util.List;

import org.springframework.stereotype.Service;

import com.udea.metria.planeacion.RedTransporte;
import com.udea.metria.planeacion.RedTransporte.EstacionSimulacion;

/** Estimaciones basadas en la misma geometría, duración y paradas de HU12. */
@Service
public class CalculadoraETA {
	private final RedTransporte red;

	public CalculadoraETA(RedTransporte red) { this.red = red; }

	Vehiculo.Posicion posicionEstacion(String id) {
		var acceso = red.estacionAcceso(id).orElseThrow(() -> new IllegalArgumentException("Estación no encontrada"));
		return new Vehiculo.Posicion(acceso.latitud(), acceso.longitud());
	}

	List<EstacionSimulacion> estaciones(String linea) {
		return red.estacionesSimulacion().stream().filter(e -> e.linea().equals(linea)).toList();
	}

	double fraccion(Vehiculo vehiculo) {
		return red.fraccionSimulada(vehiculo.linea(), vehiculo.posicion().latitud(), vehiculo.posicion().longitud());
	}

	List<Double> fracciones(String linea, List<Vehiculo> vehiculos) {
		return red.fraccionesSimuladas(linea, vehiculos.stream()
				.map(v -> new RedTransporte.CoordenadaSimulacion(v.posicion().latitud(), v.posicion().longitud())).toList());
	}

	int indice(List<EstacionSimulacion> estaciones, String id) {
		for (int i = 0; i < estaciones.size(); i++) if (estaciones.get(i).id().equals(id)) return i;
		throw new IllegalArgumentException("Estación no pertenece a la línea");
	}

	// Distancia y paradas entre una posición y una estación que está por delante.
	double segundos(List<EstacionSimulacion> estaciones, double fraccion, int destino, int direccion, int parada) {
		double meta = estaciones.get(destino).fraccion();
		double extremoInicial = estaciones.getFirst().fraccion();
		double extremoFinal = estaciones.getLast().fraccion();
		double sentidoGeometrico = Math.signum(extremoFinal - extremoInicial) * direccion;
		if ((meta - fraccion) * sentidoGeometrico < -1e-8) return Double.POSITIVE_INFINITY;
		double velocidad = Math.abs(extremoFinal - extremoInicial) / (estaciones.getFirst().duracionMin() * 60);
		double tiempo = Math.abs(meta - fraccion) / velocidad;
		if (Math.abs(meta - fraccion) < 1e-8) return 0;
		tiempo += parada;
		for (EstacionSimulacion estacion : estaciones) {
			double desde = (estacion.fraccion() - fraccion) * sentidoGeometrico;
			double hasta = (meta - estacion.fraccion()) * sentidoGeometrico;
			if (desde > 1e-8 && hasta > 1e-8) tiempo += ReglasOperacion.segundosParada(estaciones.getFirst().linea());
		}
		return tiempo;
	}

	double viajeEntre(List<EstacionSimulacion> estaciones, int inicio, int fin) {
		return segundos(estaciones, estaciones.get(inicio).fraccion(), fin, fin > inicio ? 1 : -1, 0);
	}
}
