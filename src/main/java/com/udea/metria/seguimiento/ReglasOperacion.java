package com.udea.metria.seguimiento;

import java.util.Set;

/** Parámetros simulados; no representan frecuencias oficiales. */
final class ReglasOperacion {
	private static final Set<String> METROCABLES = Set.of("H", "J", "K", "L", "M", "P");
	private static final Set<String> OTROS = Set.of("A", "B", "T");

	private ReglasOperacion() {}

	static boolean esMetrocable(String linea) {
		if (METROCABLES.contains(linea)) return true;
		if (OTROS.contains(linea)) return false;
		throw new IllegalArgumentException("Línea sin reglas de simulación: " + linea);
	}

	static int segundosParada(String linea) {
		return esMetrocable(linea) ? 10 : 60;
	}

	static double duracionCiclo(String linea, double duracionMin, int estaciones) {
		return 2 * (duracionMin * 60 + segundosParada(linea) * (estaciones - 1));
	}

	static int cantidadVehiculos(String linea, double duracionMin, int estaciones) {
		if (esMetrocable(linea)) return Math.max(2, (int) Math.ceil(duracionCiclo(linea, duracionMin, estaciones) / 20));
		// Conserva la flota previa, dimensionada con paradas de tres minutos.
		double cicloAnterior = 2 * (duracionMin * 60 + 180 * (estaciones - 1));
		return Math.max(2, (int) Math.ceil(cicloAnterior / 300));
	}
}
