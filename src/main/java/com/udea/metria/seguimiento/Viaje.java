package com.udea.metria.seguimiento;

import java.time.Instant;
import java.util.List;

import com.udea.metria.planeacion.PlaneadorRutas;
import com.udea.metria.planeacion.SegmentoRuta;

class Viaje {
	enum Estado { CAMINATA_INICIAL, ESPERANDO, EN_VEHICULO, TRANSBORDO, CAMINATA_FINAL, COMPLETADO }
	record Tramo(String linea, String inicio, String fin) {}

	final String id;
	final PlaneadorRutas.Opcion ruta;
	final List<Tramo> tramos;
	final double caminataFinalMin;
	final boolean destinoDireccion;
	final Vehiculo.Posicion posicionDestino;
	Vehiculo.Posicion posicionUsuario;
	int indice;
	Estado estado;
	String vehiculoId;
	Instant ultimoAcceso = Instant.now();

	Viaje(String id, PlaneadorRutas.Seleccion seleccion, boolean origenDireccion, boolean destinoDireccion,
			Vehiculo.Posicion posicionUsuario, Vehiculo.Posicion posicionDestino) {
		this.id = id;
		this.ruta = seleccion.opcion();
		this.caminataFinalMin = seleccion.caminataFinalMin();
		this.destinoDireccion = destinoDireccion;
		this.posicionUsuario = posicionUsuario;
		this.posicionDestino = posicionDestino;
		var agrupados = new java.util.ArrayList<Tramo>();
		for (SegmentoRuta segmento : seleccion.segmentos()) {
			if (!agrupados.isEmpty() && agrupados.getLast().linea().equals(segmento.linea())) {
				Tramo anterior = agrupados.removeLast();
				agrupados.add(new Tramo(anterior.linea(), anterior.inicio(), segmento.estacionFin()));
			} else agrupados.add(new Tramo(segmento.linea(), segmento.estacionInicio(), segmento.estacionFin()));
		}
		if (agrupados.isEmpty()) throw new IllegalArgumentException("Ruta sin transporte");
		this.tramos = List.copyOf(agrupados);
		this.estado = origenDireccion ? Estado.CAMINATA_INICIAL : Estado.ESPERANDO;
	}

	Tramo tramo() { return tramos.get(indice); }
}
