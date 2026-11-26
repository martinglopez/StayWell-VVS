package com.staywell.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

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
import com.staywell.dto.response.CustomerResponse;
import com.staywell.exception.CustomerException;
import com.staywell.service.CustomerService;

/**
 * Tests de {@link CustomerController} con {@code @WebMvcTest} + MockMvc y la seguridad real
 * de {@link AppConfig}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Particiones:
 * <ul>
 * <li>Registro (público): datos válidos | email mal formado | teléfono de 9 caracteres
 *     (límite inválido de {@code @Size(min = 10)}) | de 10 (límite válido).</li>
 * <li>Operaciones de cuenta: sin login (401) | CUSTOMER (2xx) | otro rol (debería ser 403) |
 *     excepción de dominio (400).</li>
 * <li>Listado de cuentas a borrar: ADMIN (200) | CUSTOMER u HOTEL (debería ser 403).</li>
 * </ul>
 */
@WebMvcTest(CustomerController.class)
@Import(AppConfig.class)
class CustomerControllerTest {

	private static final String BASE = "/staywell/customers";
	private static final String UPDATE_JSON = "{\"field\":\"Ana Pérez\",\"password\":\"Passw0rd@\"}";

	@Autowired
	private MockMvc mvc;

	@MockBean
	private CustomerService customerService;

	private static String registerJson(String email, String phone) {
		return """
				{"name":"Ana","email":"%s","password":"Passw0rd@","phone":"%s","gender":"FEMALE",
				 "dob":"01-01-2000","address":{"streetAddress":"Rúa Real 1","city":"Coruña",
				 "state":"Galicia","postalCode":"15001","country":"España"}}
				""".formatted(email, phone);
	}

	private static String validRegisterJson() {
		return registerJson("ana@staywell.com", "6000000000");
	}

	// ------------------------------------------------------------ POST /register

	@Test
	void register_datosValidosSinLogin_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON).content(validRegisterJson()))
				.andExpect(status().isCreated());
	}

	@Test
	void register_datosValidos_llamaAlServicio() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON).content(validRegisterJson()));

		verify(customerService).registerCustomer(any());
	}

	// Límite válido de @Size(min = 10) en el teléfono.
	@Test
	void register_telefonoDe10Caracteres_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("ana@staywell.com", "6000000000")))
				.andExpect(status().isCreated());
	}

	@Test
	void register_emailYaRegistrado_devuelve400() throws Exception {
		when(customerService.registerCustomer(any())).thenThrow(new CustomerException("Email already registered"));

		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON).content(validRegisterJson()))
				.andExpect(status().isBadRequest());
	}

	// BUG-12: registerCustomer recibe @RequestBody sin @Valid: las restricciones de
	// CustomerRequest (@Email, @Size(min = 10), @NotBlank...) no se aplican.
	@Tag("bug")
	@Test
	void register_emailMalFormado_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("esto-no-es-un-email", "6000000000")))
				.andExpect(status().isBadRequest());
	}

	// BUG-12: límite inválido, teléfono de 9 caracteres.
	@Tag("bug")
	@Test
	void register_telefonoDe9Caracteres_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("ana@staywell.com", "600000000")))
				.andExpect(status().isBadRequest());
	}

	// BUG-12: con datos inválidos la petición no debería llegar al servicio.
	@Tag("bug")
	@Test
	void register_emailMalFormado_noLlamaAlServicio() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("esto-no-es-un-email", "6000000000")));

		verify(customerService, never()).registerCustomer(any());
	}

	// ----------------------------------------------------- PUT /update/name

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updateName_cliente_devuelve200() throws Exception {
		when(customerService.updateName(any())).thenReturn("Updated name");

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isOk());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updateName_cliente_devuelveElMensajeDelServicio() throws Exception {
		when(customerService.updateName(any())).thenReturn("Updated name");

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(content().string("Updated name"));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updateName_credencialesIncorrectas_devuelve400() throws Exception {
		when(customerService.updateName(any())).thenThrow(new CustomerException("Wrong credentials"));

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isBadRequest());
	}

	@Test
	void updateName_sinLogin_devuelve401() throws Exception {
		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isUnauthorized());
	}

	// BUG-13: AppConfig protege "PUT /staywell/customers/update" con hasRole("CUSTOMER"), pero
	// esa ruta no existe (las reales son /update/name, /update/phone, /update/password): la
	// regla nunca se aplica y un HOTEL llega al endpoint de clientes.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void updateName_conRolHotel_devuelve403() throws Exception {
		when(customerService.updateName(any())).thenReturn("Updated name");

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isForbidden());
	}

	// ------------------------------------------------ PUT /update/password y /phone

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updatePassword_cliente_devuelve200() throws Exception {
		when(customerService.updatePassword(any())).thenReturn("Updated password");

		mvc.perform(put(BASE + "/update/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"newPassword\":\"N3wPass@word\",\"currentPassword\":\"Passw0rd@\"}"))
				.andExpect(status().isOk());
	}

	// Derivado de PiTest: con solo comprobar el 200 sobrevivía el mutante "return null".
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updatePassword_cliente_devuelveElMensajeDelServicio() throws Exception {
		when(customerService.updatePassword(any())).thenReturn("Updated password");

		mvc.perform(put(BASE + "/update/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"newPassword\":\"N3wPass@word\",\"currentPassword\":\"Passw0rd@\"}"))
				.andExpect(content().string("Updated password"));
	}

	// Derivado de PiTest.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updatePhone_cliente_devuelveElMensajeDelServicio() throws Exception {
		when(customerService.updatePhone(any())).thenReturn("Updated phone");

		mvc.perform(put(BASE + "/update/phone").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"6111111111\",\"password\":\"Passw0rd@\"}"))
				.andExpect(content().string("Updated phone"));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updatePhone_cliente_devuelve200() throws Exception {
		when(customerService.updatePhone(any())).thenReturn("Updated phone");

		mvc.perform(put(BASE + "/update/phone").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"6111111111\",\"password\":\"Passw0rd@\"}"))
				.andExpect(status().isOk());
	}

	// ------------------------------------------------------------ DELETE /delete

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void delete_cliente_devuelve200() throws Exception {
		when(customerService.deleteCustomer(any())).thenReturn("Account scheduled for deletion");

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isOk());
	}

	// Derivado de PiTest.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void delete_cliente_devuelveElMensajeDelServicio() throws Exception {
		when(customerService.deleteCustomer(any())).thenReturn("Account scheduled for deletion");

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(content().string("Account scheduled for deletion"));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void delete_reservasPendientes_devuelve400() throws Exception {
		when(customerService.deleteCustomer(any())).thenThrow(new CustomerException("Pending reservations"));

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isBadRequest());
	}

	@Test
	void delete_sinLogin_devuelve401() throws Exception {
		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isUnauthorized());
	}

	// ------------------------------------------------------- GET /view-profile

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void viewProfile_cliente_devuelveSuPerfil() throws Exception {
		when(customerService.viewProfile()).thenReturn(CustomerResponse.builder().customerId(1L).name("Ana").build());

		mvc.perform(get(BASE + "/view-profile")).andExpect(jsonPath("$.name").value("Ana"));
	}

	@Test
	void viewProfile_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/view-profile")).andExpect(status().isUnauthorized());
	}

	// -------------------------------------------------- GET /get/to-be-deleted

	@Test
	@WithMockUser(roles = "ADMIN")
	void toBeDeleted_admin_devuelve200() throws Exception {
		when(customerService.getToBeDeletedCustomers()).thenReturn(List.of());

		mvc.perform(get(BASE + "/get/to-be-deleted")).andExpect(status().isOk());
	}

	// Derivado de PiTest.
	@Test
	@WithMockUser(roles = "ADMIN")
	void toBeDeleted_admin_devuelveLaListaDelServicio() throws Exception {
		when(customerService.getToBeDeletedCustomers())
				.thenReturn(List.of(CustomerResponse.builder().customerId(1L).name("Ana").build()));

		mvc.perform(get(BASE + "/get/to-be-deleted")).andExpect(jsonPath("$[0].name").value("Ana"));
	}

	// BUG-13: la regla hasRole("ADMIN") está puesta sobre "/staywell/customers/getToBeDeletedAccounts",
	// pero el endpoint real es "/get/to-be-deleted": cualquier usuario autenticado ve los datos
	// personales de las cuentas pendientes de borrado.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void toBeDeleted_conRolCliente_devuelve403() throws Exception {
		when(customerService.getToBeDeletedCustomers()).thenReturn(List.of());

		mvc.perform(get(BASE + "/get/to-be-deleted")).andExpect(status().isForbidden());
	}

	// BUG-13: idem con un HOTEL.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void toBeDeleted_conRolHotel_devuelve403() throws Exception {
		when(customerService.getToBeDeletedCustomers()).thenReturn(List.of());

		mvc.perform(get(BASE + "/get/to-be-deleted")).andExpect(status().isForbidden());
	}

	@Test
	void toBeDeleted_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/to-be-deleted")).andExpect(status().isUnauthorized());
	}
}
