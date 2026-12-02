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

// Tests de LogoutController con @WebMvcTest, MockMvc y la seguridad de AppConfig.
// Casos: los tres endpoints (admins, customers, hotels), con login y sin login.
// La rama de auth == null no se puede alcanzar por HTTP porque la seguridad responde 401 antes.
// Esa rama se prueba en LogoutControllerUnitTest, llamando al método directamente.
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
