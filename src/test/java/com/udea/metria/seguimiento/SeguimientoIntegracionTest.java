package com.udea.metria.seguimiento;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;
import static org.mockito.Mockito.mock;

import com.udea.metria.ConfiguracionBasePruebas;
import com.udea.metria.planeacion.RedTransporte;
import com.udea.metria.planeacion.PlaneadorRutas;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(ConfiguracionBasePruebas.class)
@AutoConfigureMockMvc
class SeguimientoIntegracionTest {
	@Autowired MockMvc mvc;
	@Autowired ProveedorPosicion proveedor;
	@Autowired RedTransporte red;
	@Autowired JdbcTemplate jdbc;
	@Autowired PlaneadorRutas planeador;
	@Autowired ObjectMapper json;

	@Test
	void esperaMaximaEnCadaEstacionYSentidoDuranteUnCicloCompleto() {
		Map<String, List<RedTransporte.EstacionSimulacion>> lineas = red.estacionesSimulacion().stream()
				.collect(Collectors.groupingBy(RedTransporte.EstacionSimulacion::linea));
		assertEquals(9, lineas.size());
		var servicio = new ServicioSeguimiento(mock(PlaneadorRutas.class), mock(ProveedorPosicion.class),
				new CalculadoraETA(red));
		for (var entrada : lineas.entrySet()) {
			var estaciones = entrada.getValue();
			double ciclo = ReglasOperacion.duracionCiclo(entrada.getKey(), estaciones.getFirst().duracionMin(), estaciones.size());
			int cantidad = ReglasOperacion.cantidadVehiculos(entrada.getKey(), estaciones.getFirst().duracionMin(), estaciones.size());
			List<SimuladorPosiciones.Estado> estados = new ArrayList<>();
			for (int i = 0; i < cantidad; i++) {
				var estado = new SimuladorPosiciones.Estado("v" + i, estaciones, 0, 1);
				estado.avanzar(i * ciclo / cantidad);
				estados.add(estado);
			}
			for (int segundo = 0; segundo < ciclo; segundo += 5) {
				List<Vehiculo> flota = estados.stream().map(e -> new Vehiculo(e.id, entrada.getKey(),
						new Vehiculo.Posicion(6, e.fraccion),
						e.direccion == 1 ? Vehiculo.Sentido.IDA : Vehiculo.Sentido.VUELTA,
						new Vehiculo.Estacion(estaciones.get(e.proxima()).id(), ""), (int) Math.ceil(e.parada))).toList();
				for (int estacion = 0; estacion < estaciones.size(); estacion++) {
					for (int sentido : new int[] { -1, 1 }) {
						if ((estacion == 0 && sentido == -1) || (estacion == estaciones.size() - 1 && sentido == 1)) continue;
						double minima = Double.POSITIVE_INFINITY;
						for (Vehiculo vehiculo : flota) {
							minima = Math.min(minima, servicio.candidato(vehiculo, estaciones, estacion, sentido,
									vehiculo.posicion().longitud()).espera());
						}
						double limite = ReglasOperacion.esMetrocable(entrada.getKey()) ? 21 : 300;
						assertTrue(minima <= limite + .000001, entrada.getKey() + " estación " + estacion
								+ " sentido " + sentido + " segundo " + segundo + " espera " + minima);
					}
				}
				estados.forEach(e -> e.avanzar(5));
			}
		}
	}

	@Test
	void cabinasLleganYSalenCadaVeinteSegundosPorEstacionYSentido() {
		var lineas = red.estacionesSimulacion().stream()
				.collect(Collectors.groupingBy(RedTransporte.EstacionSimulacion::linea));
		for (var entrada : lineas.entrySet()) {
			if (!ReglasOperacion.esMetrocable(entrada.getKey())) continue;
			var estaciones = entrada.getValue();
			double ciclo = ReglasOperacion.duracionCiclo(entrada.getKey(), estaciones.getFirst().duracionMin(), estaciones.size());
			int cantidad = ReglasOperacion.cantidadVehiculos(entrada.getKey(), estaciones.getFirst().duracionMin(), estaciones.size());
			List<SimuladorPosiciones.Estado> estados = new ArrayList<>();
			for (int i = 0; i < cantidad; i++) {
				var estado = new SimuladorPosiciones.Estado("v" + i, estaciones, 0, 1);
				estado.avanzar(i * ciclo / cantidad);
				estados.add(estado);
			}
			record Parada(int estacion, int sentido) {}
			Map<String, Parada> anteriores = new HashMap<>();
			Map<String, Integer> ultimo = new HashMap<>();
			Map<String, Integer> cantidadEventos = new HashMap<>();
			for (int segundo = 0; segundo < ciclo + 50; segundo += 5) {
				for (var estado : estados) {
					Parada anterior = anteriores.get(estado.id);
					Parada actual = estado.parada > 0 ? new Parada(estado.indice, estado.direccion) : null;
					if (segundo >= 25 && !java.util.Objects.equals(actual, anterior)) {
						if (anterior != null) {
							boolean terminal = anterior.estacion() == 0 || anterior.estacion() == estaciones.size() - 1;
							registrarEvento("sale:" + anterior.estacion() + ":" + (terminal ? -anterior.sentido() : anterior.sentido()),
									segundo, entrada.getKey(), ultimo, cantidadEventos);
						}
						if (actual != null) registrarEvento("llega:" + actual.estacion() + ":" + actual.sentido(),
								segundo, entrada.getKey(), ultimo, cantidadEventos);
					}
					if (actual == null) anteriores.remove(estado.id);
					else anteriores.put(estado.id, actual);
					estado.avanzar(5);
				}
			}
			for (int estacion = 0; estacion < estaciones.size(); estacion++) {
				for (int sentido : new int[] { -1, 1 }) {
					if ((estacion > 0 && sentido == 1) || (estacion < estaciones.size() - 1 && sentido == -1))
						assertTrue(cantidadEventos.getOrDefault("llega:" + estacion + ":" + sentido, 0) > 2);
					if ((estacion < estaciones.size() - 1 && sentido == 1) || (estacion > 0 && sentido == -1))
						assertTrue(cantidadEventos.getOrDefault("sale:" + estacion + ":" + sentido, 0) > 2);
				}
			}
		}
	}

	private static void registrarEvento(String evento, int segundo, String linea,
			Map<String, Integer> ultimo, Map<String, Integer> conteo) {
		Integer anterior = ultimo.put(evento, segundo);
		if (anterior != null) assertTrue(segundo - anterior >= 15 && segundo - anterior <= 25,
				linea + " " + evento + ": intervalo " + (segundo - anterior) + " s");
		conteo.merge(evento, 1, Integer::sum);
	}

	@Test
	void iniciaRutaRealConsultaYFinaliza() throws Exception {
		var origen = new PlaneadorRutas.LugarEntrada("ESTACION", "metro-22", null, null);
		var destino = new PlaneadorRutas.LugarEntrada("ESTACION", "metro-20", null, null);
		var ruta = planeador.planear(new PlaneadorRutas.Solicitud(origen, destino)).rutas().getFirst();
		var solicitud = new ServicioSeguimiento.Solicitud(origen, destino, ruta.etiquetas().getFirst(), ruta.claveRuta());
		var respuesta = mvc.perform(post("/api/seguimiento/viajes").contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(solicitud)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.ruta.trazados").isArray())
				.andExpect(jsonPath("$.posicionUsuario.latitud").isNumber())
				.andExpect(jsonPath("$.vehiculos.length()").value(41))
				.andExpect(jsonPath("$.estado").isString()).andReturn().getResponse().getContentAsString();
		String id = json.readTree(respuesta).path("id").asString();
		mvc.perform(get("/api/seguimiento/viajes/{id}", id)).andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(delete("/api/seguimiento/viajes/{id}", id)).andExpect(status().isNoContent());
		mvc.perform(get("/api/seguimiento/viajes/{id}", id)).andExpect(status().isNotFound());
		var equivocada = new ServicioSeguimiento.Solicitud(origen, destino, ruta.etiquetas().getFirst(), "0".repeat(64));
		mvc.perform(post("/api/seguimiento/viajes").contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(equivocada))).andExpect(status().isConflict());
	}

	@Test
	void entregaFlotaCompartidaYContratoSinCache() throws Exception {
		var instantanea = proveedor.obtenerVehiculos();
		assertTrue(instantanea.vehiculos().size() > 18);
		assertEquals(41, proveedor.obtenerVehiculosDeLinea("A").vehiculos().size());
		mvc.perform(get("/api/seguimiento/vehiculos"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.actualizadoEn").isString())
				.andExpect(jsonPath("$.vehiculos.length()").value(instantanea.vehiculos().size()))
				.andExpect(jsonPath("$.vehiculos[0].posicion.latitud").isNumber())
				.andExpect(jsonPath("$.vehiculos[0].siguienteEstacion.id").isString());
	}

	@Test
	void posicionesInicialesEIntermediasEstanSobreTrazadosReales() {
		for (var estacion : red.estacionesSimulacion()) {
			var punto = red.posicionSimulada(estacion.linea(), estacion.fraccion());
			Double distancia = jdbc.queryForObject("""
					SELECT public.ST_Distance(trazado::public.geography,
					  public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326)::public.geography)
					FROM metria.linea_ruta WHERE id = ?
					""", Double.class, punto.longitud(), punto.latitud(), estacion.linea());
			assertNotNull(distancia);
			assertTrue(distancia < 1, "Punto fuera del trazado: " + estacion.linea());
		}
		for (var vehiculo : proveedor.obtenerVehiculos().vehiculos()) {
			assertTrue(Double.isFinite(vehiculo.posicion().latitud()));
			assertNotNull(vehiculo.siguienteEstacion());
		}
		var punto = red.posicionSimulada("A", 0.5);
		Double distancia = jdbc.queryForObject("""
				SELECT public.ST_Distance(trazado::public.geography,
				public.ST_SetSRID(public.ST_MakePoint(?, ?), 4326)::public.geography)
				FROM metria.linea_ruta WHERE id = 'A'
				""", Double.class, punto.longitud(), punto.latitud());
		assertTrue(distancia < 1);
	}
}
