package com.staywell.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

/**
 * Tests de unidad de {@link LogoutController}, llamando a los métodos directamente (sin Spring).
 *
 * <p>Por HTTP no se puede llegar a la rama de usuario no autenticado, porque la seguridad corta
 * antes con 401 (ver {@link LogoutControllerTest}). Como unidad, el controlador sí la tiene, y
 * PiTest y JaCoCo la marcaban sin cubrir.
 *
 * <p>Particiones de {@code auth}: {@code null} | token sin autenticar | token autenticado
 * (este último ya está cubierto por {@link LogoutControllerTest}).
 */
class LogoutControllerUnitTest {

	private final LogoutController controller = new LogoutController();

	private ResponseEntity<String> logoutCliente(Authentication auth) {
		return controller.customerLogoutHandler(new MockHttpServletRequest(), new MockHttpServletResponse(), auth);
	}

	@Test
	void logout_sinAutenticacion_devuelve401() {
		ResponseEntity<String> respuesta = logoutCliente(null);

		assertEquals(HttpStatus.UNAUTHORIZED, respuesta.getStatusCode());
	}

	@Test
	void logout_sinAutenticacion_devuelveMensajeDeError() {
		ResponseEntity<String> respuesta = logoutCliente(null);

		assertEquals("You must be logged in to access this endpoint", respuesta.getBody());
	}

	// El constructor de dos argumentos crea el token con isAuthenticated() = false.
	@Test
	void logout_tokenNoAutenticado_devuelve401() {
		Authentication noAutenticado = new UsernamePasswordAuthenticationToken("cliente@staywell.com", "x");

		ResponseEntity<String> respuesta = logoutCliente(noAutenticado);

		assertEquals(HttpStatus.UNAUTHORIZED, respuesta.getStatusCode());
	}
}
