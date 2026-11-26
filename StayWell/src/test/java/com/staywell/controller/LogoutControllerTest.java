package com.staywell.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.staywell.config.AppConfig;

/**
 * Tests de {@link LogoutController} con {@code @WebMvcTest} + MockMvc y la seguridad real de
 * {@link AppConfig}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Particiones: los tres endpoints (admins, customers, hotels) × con login | sin login.
 * La rama {@code auth == null} del controlador es inalcanzable por HTTP: la cadena de
 * seguridad corta antes con 401. Se prueba llamando al método directamente en
 * {@link LogoutControllerUnitTest}.
 */
@WebMvcTest(LogoutController.class)
@Import(AppConfig.class)
class LogoutControllerTest {

	@Autowired
	private MockMvc mvc;

	@ParameterizedTest(name = "POST /staywell/{0}/logout con login -> 200")
	@ValueSource(strings = { "admins", "customers", "hotels" })
	@WithMockUser
	void logout_conLogin_devuelve200(String who) throws Exception {
		mvc.perform(post("/staywell/" + who + "/logout")).andExpect(status().isOk());
	}

	// Derivado de PiTest: con el mensaje solo en /customers sobrevivía "return null" en los otros dos.
	@ParameterizedTest(name = "POST /staywell/{0}/logout con login -> mensaje de confirmación")
	@ValueSource(strings = { "admins", "customers", "hotels" })
	@WithMockUser
	void logout_conLogin_devuelveMensajeDeConfirmacion(String who) throws Exception {
		mvc.perform(post("/staywell/" + who + "/logout")).andExpect(content().string("You have been logged out"));
	}

	@ParameterizedTest(name = "POST /staywell/{0}/logout sin login -> 401")
	@ValueSource(strings = { "admins", "customers", "hotels" })
	void logout_sinLogin_devuelve401(String who) throws Exception {
		mvc.perform(post("/staywell/" + who + "/logout")).andExpect(status().isUnauthorized());
	}
}
