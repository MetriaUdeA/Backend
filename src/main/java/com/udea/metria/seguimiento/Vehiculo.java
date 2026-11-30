package com.udea.metria.seguimiento;

/** Instantánea inmutable compartida por todos los consumidores. */
public record Vehiculo(String id, String linea, Posicion posicion, Sentido sentido,
		Estacion siguienteEstacion, int segundosParadaRestantes) {
	public record Posicion(double latitud, double longitud) {}
	public record Estacion(String id, String nombre) {}
	public enum Sentido { IDA, VUELTA }
}
