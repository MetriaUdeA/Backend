package com.udea.metria;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ConfiguracionPuertoTest {

	private String puerto(MockEnvironment entorno) throws IOException {
		var propiedades = new Properties();
		try (var archivo = getClass().getResourceAsStream("/application.properties")) {
			propiedades.load(archivo);
		}
		return entorno.resolveRequiredPlaceholders(propiedades.getProperty("server.port"));
	}

	@Test
	void usaPuertoAsignadoPorRender() throws IOException {
		assertEquals("10000", puerto(new MockEnvironment().withProperty("PORT", "10000")));
	}

	@Test
	void usaPuertoLocalSiNoHayPuertoAsignado() throws IOException {
		assertEquals("8080", puerto(new MockEnvironment()));
	}
}
