package com.staywell.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
import com.staywell.dto.response.HotelResponse;
import com.staywell.exception.HotelException;
import com.staywell.service.HotelService;

/**
 * Tests de {@link HotelController} con {@code @WebMvcTest} + MockMvc y la seguridad real de
 * {@link AppConfig}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Particiones:
 * <ul>
 * <li>Registro (público, con {@code @Valid}): válido | email mal formado | sin tipo de hotel |
 *     ciudad de 3 caracteres (límite inválido de {@code @Size(min = 4)}) | de 4 (límite válido).</li>
 * <li>Actualizaciones: sin login (401) | HOTEL (2xx) | CUSTOMER (debería ser 403) |
 *     excepción de dominio (400).</li>
 * <li>Consultas GET: existe (debería ser 200) | no existe (400).</li>
 * </ul>
 */
@WebMvcTest(HotelController.class)
@Import(AppConfig.class)
class HotelControllerTest {

	private static final String BASE = "/staywell/hotels";
	private static final String UPDATE_JSON = "{\"field\":\"Hotel Orzán\",\"password\":\"Passw0rd@\"}";

	@Autowired
	private MockMvc mvc;

	@MockBean
	private HotelService hotelService;

	private static String registerJson(String email, String city, String hotelType) {
		String type = hotelType == null ? "" : ",\"hotelType\":\"" + hotelType + "\"";
		return """
				{"name":"Hotel Riazor","hotelEmail":"%s","hotelPhone":"6000000000","hotelTelephone":"981000000",
				 "password":"Passw0rd@","amenities":["wifi"],
				 "address":{"streetAddress":"Rúa Real 1","city":"%s","state":"Galicia","postalCode":"15001","country":"España"}%s}
				""".formatted(email, city, type);
	}

	private static String validRegisterJson() {
		return registerJson("riazor@staywell.com", "Coruña", "HOTEL");
	}

	private static HotelResponse sampleHotel() {
		return HotelResponse.builder().hotelId(1L).name("Hotel Riazor").build();
	}

	// ------------------------------------------------------------ POST /register

	@Test
	void register_datosValidosSinLogin_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON).content(validRegisterJson()))
				.andExpect(status().isCreated());
	}

	// Límite válido de @Size(min = 4) en la ciudad.
	@Test
	void register_ciudadDe4Caracteres_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("riazor@staywell.com", "Lugo", "HOTEL")))
				.andExpect(status().isCreated());
	}

	// Límite inválido: ciudad de 3 caracteres (validación anidada de Address).
	@Test
	void register_ciudadDe3Caracteres_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("riazor@staywell.com", "Vgo", "HOTEL")))
				.andExpect(status().isBadRequest());
	}

	@Test
	void register_emailMalFormado_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("no-es-un-email", "Coruña", "HOTEL")))
				.andExpect(status().isBadRequest());
	}

	@Test
	void register_emailMalFormado_respondeValidationError() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("no-es-un-email", "Coruña", "HOTEL")))
				.andExpect(jsonPath("$.message").value("Validation Error"));
	}

	@Test
	void register_emailMalFormado_noLlamaAlServicio() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("no-es-un-email", "Coruña", "HOTEL")));

		verify(hotelService, never()).registerHotel(any());
	}

	@Test
	void register_sinTipoDeHotel_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("riazor@staywell.com", "Coruña", null)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void register_tipoDeHotelInexistente_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON)
				.content(registerJson("riazor@staywell.com", "Coruña", "CASTILLO")))
				.andExpect(status().isBadRequest());
	}

	@Test
	void register_emailDuplicado_devuelve400() throws Exception {
		when(hotelService.registerHotel(any())).thenThrow(new HotelException("Email already registered"));

		mvc.perform(post(BASE + "/register").contentType(MediaType.APPLICATION_JSON).content(validRegisterJson()))
				.andExpect(status().isBadRequest());
	}

	// ------------------------------------------------------------- PUT /update/*

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateName_hotel_devuelve202() throws Exception {
		when(hotelService.updateName(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePhone_hotel_devuelve202() throws Exception {
		when(hotelService.updatePhone(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/phone").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateTelephone_hotel_devuelve202() throws Exception {
		when(hotelService.updateTelephone(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/telephone").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateHotelType_hotel_devuelve202() throws Exception {
		when(hotelService.updateHotelType(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/hoteltype").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"RESORT\",\"password\":\"Passw0rd@\"}"))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePassword_hotel_devuelve200() throws Exception {
		when(hotelService.updatePassword(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"newPassword\":\"N3wPass@word\",\"currentPassword\":\"Passw0rd@\"}"))
				.andExpect(status().isOk());
	}

	// Derivado de PiTest: con solo comprobar el 200 sobrevivía el mutante "return null".
	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePassword_hotel_devuelveElMensajeDelServicio() throws Exception {
		when(hotelService.updatePassword(any())).thenReturn("Updated password");

		mvc.perform(put(BASE + "/update/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"newPassword\":\"N3wPass@word\",\"currentPassword\":\"Passw0rd@\"}"))
				.andExpect(content().string("Updated password"));
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateName_credencialesIncorrectas_devuelve400() throws Exception {
		when(hotelService.updateName(any())).thenThrow(new HotelException("Wrong credentials"));

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isBadRequest());
	}

	@Test
	void updateName_sinLogin_devuelve401() throws Exception {
		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isUnauthorized());
	}

	// BUG-15: AppConfig no restringe por rol la gestión del hotel: un CUSTOMER llega a
	// /staywell/hotels/update/**.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updateName_conRolCliente_devuelve403() throws Exception {
		when(hotelService.updateName(any())).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/name").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------ GET

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void getById_existente_devuelveElHotel() throws Exception {
		when(hotelService.getHotelById(1L)).thenReturn(sampleHotel());

		mvc.perform(get(BASE + "/get/by-id/1")).andExpect(jsonPath("$.name").value("Hotel Riazor"));
	}

	// BUG-16: las consultas GET devuelven 302 FOUND (redirección, sin cabecera Location) en vez
	// de 200 OK; un cliente HTTP lo trata como redirección y no como respuesta con datos.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void getById_existente_devuelve200() throws Exception {
		when(hotelService.getHotelById(1L)).thenReturn(sampleHotel());

		mvc.perform(get(BASE + "/get/by-id/1")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void getById_inexistente_devuelve400() throws Exception {
		when(hotelService.getHotelById(9L)).thenThrow(new HotelException("Hotel not found"));

		mvc.perform(get(BASE + "/get/by-id/9")).andExpect(status().isBadRequest());
	}

	@Test
	void getById_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/by-id/1")).andExpect(status().isUnauthorized());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void nearMe_cliente_devuelveLosHotelesDelServicio() throws Exception {
		when(hotelService.getHotelsNearMe()).thenReturn(List.of(sampleHotel(), sampleHotel()));

		mvc.perform(get(BASE + "/near-me")).andExpect(jsonPath("$.length()").value(2));
	}

	// BUG-16: idem en /near-me.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void nearMe_cliente_devuelve200() throws Exception {
		when(hotelService.getHotelsNearMe()).thenReturn(List.of(sampleHotel()));

		mvc.perform(get(BASE + "/near-me")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void inCity_cliente_pasaLaCiudadAlServicio() throws Exception {
		when(hotelService.getHotelsInCity("Coruña")).thenReturn(List.of(sampleHotel()));

		mvc.perform(get(BASE + "/in-city/Coruña"));

		verify(hotelService).getHotelsInCity("Coruña");
	}

	// Derivado de PiTest.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void inCity_cliente_devuelveLosHotelesDelServicio() throws Exception {
		when(hotelService.getHotelsInCity("Coruña")).thenReturn(List.of(sampleHotel()));

		mvc.perform(get(BASE + "/in-city/Coruña")).andExpect(jsonPath("$[0].name").value("Hotel Riazor"));
	}

	// BUG-16: idem en /in-city/{city}.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void inCity_cliente_devuelve200() throws Exception {
		when(hotelService.getHotelsInCity("Coruña")).thenReturn(List.of(sampleHotel()));

		mvc.perform(get(BASE + "/in-city/Coruña")).andExpect(status().isOk());
	}
}
