package com.staywell.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

// Tests de unidad de LogoutController: se llama a los métodos directamente, sin Spring.
// Por HTTP no se llega a la rama del usuario sin autenticar (ver LogoutControllerTest), pero
// JaCoCo y PiTest la marcaban sin cubrir.
// Casos de auth: null / token sin autenticar. El token autenticado ya está en LogoutControllerTest.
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
