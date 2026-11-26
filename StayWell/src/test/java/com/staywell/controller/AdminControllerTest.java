package com.staywell.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.staywell.config.AppConfig;
import com.staywell.exception.AdminException;
import com.staywell.model.Admin;
import com.staywell.service.AdminService;

/**
 * Tests de {@link AdminController} con {@code @WebMvcTest} + MockMvc y la seguridad real de
 * {@link AppConfig}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Particiones de {@code POST /staywell/admins/register}: datos válidos | email mal formado |
 * campos en blanco; sin login | con rol ADMIN; servicio correcto | excepción de dominio.
 */
@WebMvcTest(AdminController.class)
@Import(AppConfig.class)
class AdminControllerTest {

	private static final String URL = "/staywell/admins/register";

	@Autowired
	private MockMvc mvc;

	@MockBean
	private AdminService adminService;

	private static String adminJson(String email, String mobile) {
		return "{\"name\":\"Root\",\"email\":\"%s\",\"mobile\":\"%s\",\"password\":\"Passw0rd@\"}"
				.formatted(email, mobile);
	}

	private static Admin savedAdmin() {
		return new Admin(1, "Root", "root@staywell.com", "6000000000", "$2a$10$hash", null);
	}

	@Test
	@WithMockUser(roles = "ADMIN")
	void register_adminConDatosValidos_devuelve201() throws Exception {
		when(adminService.registerAdmin(any())).thenReturn(savedAdmin());

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", "6000000000")))
				.andExpect(status().isCreated());
	}

	@Test
	@WithMockUser(roles = "ADMIN")
	void register_correcto_devuelveElAdminCreado() throws Exception {
		when(adminService.registerAdmin(any())).thenReturn(savedAdmin());

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", "6000000000")))
				.andExpect(jsonPath("$.email").value("root@staywell.com"));
	}

	// Admin.password es WRITE_ONLY: la respuesta no debe incluir el hash.
	@Test
	@WithMockUser(roles = "ADMIN")
	void register_correcto_noDevuelveLaContrasena() throws Exception {
		when(adminService.registerAdmin(any())).thenReturn(savedAdmin());

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", "6000000000")))
				.andExpect(jsonPath("$.password").doesNotExist());
	}

	@Test
	@WithMockUser(roles = "ADMIN")
	void register_emailDuplicado_devuelve400() throws Exception {
		when(adminService.registerAdmin(any())).thenThrow(new AdminException("Email already registered"));

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", "6000000000")))
				.andExpect(status().isBadRequest());
	}

	// BUG-20: AppConfig marca POST /staywell/admins/register como permitAll(): cualquier
	// usuario anónimo puede crearse una cuenta de administrador.
	@Tag("bug")
	@Test
	void register_sinLogin_devuelve401() throws Exception {
		when(adminService.registerAdmin(any())).thenReturn(savedAdmin());

		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", "6000000000")))
				.andExpect(status().isUnauthorized());
	}

	// BUG-12: registerAdmin recibe la entidad Admin sin @Valid: sus @Email/@NotBlank no se aplican.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "ADMIN")
	void register_emailMalFormado_devuelve400() throws Exception {
		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("no-es-un-email", "6000000000")))
				.andExpect(status().isBadRequest());
	}

	// BUG-12: campos obligatorios en blanco llegan al servicio.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "ADMIN")
	void register_movilEnBlanco_noLlamaAlServicio() throws Exception {
		mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(adminJson("root@staywell.com", " ")));

		verify(adminService, never()).registerAdmin(any());
	}
}
