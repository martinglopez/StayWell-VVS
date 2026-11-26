package com.staywell.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
import com.staywell.dto.response.RoomResponse;
import com.staywell.exception.RoomException;
import com.staywell.service.RoomService;

/**
 * Tests de {@link RoomController} con {@code @WebMvcTest} + MockMvc y la seguridad real de
 * {@link AppConfig}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Particiones:
 * <ul>
 * <li>Alta {@code POST /add} (única regla por rol de AppConfig: HOTEL): sin login (401) |
 *     CUSTOMER (403) | HOTEL (201).</li>
 * <li>DTO {@code RoomRequest}: precio 99 / 100 (límites de {@code @Min(100)}); número de
 *     habitación 0 / 1 y personas 0 / 1 (límites de {@code @Min(1)}); sin tipo ({@code @NotNull}).</li>
 * <li>Actualizar y borrar: HOTEL (2xx) | CUSTOMER (debería ser 403) | excepción (400).</li>
 * <li>Consultas GET: datos (debería ser 200); {@code DateRequest} con fecha pasada (400).</li>
 * </ul>
 */
@WebMvcTest(RoomController.class)
@Import(AppConfig.class)
class RoomControllerTest {

	private static final String BASE = "/staywell/rooms";
	private static final String UPDATE_JSON = "{\"field\":\"150\",\"password\":\"Passw0rd@\"}";
	private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd-MM-yyyy");

	@Autowired
	private MockMvc mvc;

	@MockBean
	private RoomService roomService;

	private static String roomJson(int roomNumber, int persons, int price) {
		return """
				{"password":"Passw0rd@","roomNumber":%d,"roomType":"AC","noOfPerson":%d,"price":%d,"available":true}
				""".formatted(roomNumber, persons, price);
	}

	private static String validRoomJson() {
		return roomJson(101, 2, 150);
	}

	private static String datesJson(LocalDate in, LocalDate out) {
		return "{\"checkIn\":\"%s\",\"checkOut\":\"%s\"}".formatted(in.format(DMY), out.format(DMY));
	}

	private static RoomResponse sampleRoom() {
		return RoomResponse.builder().roomId(7L).roomNumber(101).noOfPerson(2).available(true).build();
	}

	// ---------------------------------------------------------------- POST /add

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_hotelConDatosValidos_devuelve201() throws Exception {
		when(roomService.addRoom(any())).thenReturn(sampleRoom());

		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()))
				.andExpect(status().isCreated());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_hotelConDatosValidos_devuelveLaHabitacion() throws Exception {
		when(roomService.addRoom(any())).thenReturn(sampleRoom());

		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()))
				.andExpect(jsonPath("$.roomNumber").value(101));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void add_conRolCliente_devuelve403() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()))
				.andExpect(status().isForbidden());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void add_conRolCliente_noLlamaAlServicio() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()));

		verify(roomService, never()).addRoom(any());
	}

	@Test
	void add_sinLogin_devuelve401() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()))
				.andExpect(status().isUnauthorized());
	}

	// Límite válido de @Min(100) en el precio.
	@Test
	@WithMockUser(roles = "HOTEL")
	void add_precio100_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(roomJson(101, 2, 100)))
				.andExpect(status().isCreated());
	}

	// Límite inválido de @Min(100).
	@Test
	@WithMockUser(roles = "HOTEL")
	void add_precio99_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(roomJson(101, 2, 99)))
				.andExpect(status().isBadRequest());
	}

	// Límite válido de @Min(1) en número de habitación y personas.
	@Test
	@WithMockUser(roles = "HOTEL")
	void add_habitacion1YUnaPersona_devuelve201() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(roomJson(1, 1, 150)))
				.andExpect(status().isCreated());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_numeroDeHabitacion0_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(roomJson(0, 2, 150)))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_ceroPersonas_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(roomJson(101, 0, 150)))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_sinTipoDeHabitacion_devuelve400() throws Exception {
		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"Passw0rd@\",\"roomNumber\":101,\"noOfPerson\":2,\"price\":150,\"available\":true}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void add_numeroDuplicado_devuelve400() throws Exception {
		when(roomService.addRoom(any())).thenThrow(new RoomException("Room already exists"));

		mvc.perform(post(BASE + "/add").contentType(MediaType.APPLICATION_JSON).content(validRoomJson()))
				.andExpect(status().isBadRequest());
	}

	// ----------------------------------------------------------- PUT /update/*

	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePrice_hotel_devuelve202() throws Exception {
		when(roomService.updatePrice(any(), eq(7L))).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/price/7").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateRoomType_hotel_devuelve202() throws Exception {
		when(roomService.updateRoomType(any(), eq(7L))).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/roomtype/7").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"NON_AC\",\"password\":\"Passw0rd@\"}"))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateNoOfPerson_hotel_devuelve202() throws Exception {
		when(roomService.updateNoOfPerson(any(), eq(7L))).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/no-of-person/7").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"3\",\"password\":\"Passw0rd@\"}"))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updateAvailability_hotel_devuelve202() throws Exception {
		when(roomService.updateAvailable(any(), eq(7L))).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/availability/7").contentType(MediaType.APPLICATION_JSON)
				.content("{\"field\":\"false\",\"password\":\"Passw0rd@\"}"))
				.andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePrice_pasaElIdDeLaRutaAlServicio() throws Exception {
		mvc.perform(put(BASE + "/update/price/7").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON));

		verify(roomService).updatePrice(any(), eq(7L));
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void updatePrice_credencialesIncorrectas_devuelve400() throws Exception {
		when(roomService.updatePrice(any(), eq(7L))).thenThrow(new RoomException("Wrong credentials!"));

		mvc.perform(put(BASE + "/update/price/7").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isBadRequest());
	}

	@Test
	void updatePrice_sinLogin_devuelve401() throws Exception {
		mvc.perform(put(BASE + "/update/price/7").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isUnauthorized());
	}

	// BUG-15: solo POST /rooms/add exige HOTEL; un CUSTOMER puede cambiar el precio.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void updatePrice_conRolCliente_devuelve403() throws Exception {
		when(roomService.updatePrice(any(), eq(7L))).thenReturn("Updated");

		mvc.perform(put(BASE + "/update/price/7").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isForbidden());
	}

	// --------------------------------------------------------------- DELETE

	@Test
	@WithMockUser(roles = "HOTEL")
	void delete_hotel_devuelve200() throws Exception {
		when(roomService.removeRoom(any())).thenReturn("Room removed");

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isOk());
	}

	// Derivado de PiTest: con solo comprobar el 200 sobrevivía el mutante "return null".
	@Test
	@WithMockUser(roles = "HOTEL")
	void delete_hotel_devuelveElMensajeDelServicio() throws Exception {
		when(roomService.removeRoom(any())).thenReturn("Room removed");

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(content().string("Room removed"));
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void delete_conReservasPendientes_devuelve400() throws Exception {
		when(roomService.removeRoom(any())).thenThrow(new RoomException("Booked Room can't be removed"));

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isBadRequest());
	}

	// BUG-15: un CUSTOMER puede borrar habitaciones.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void delete_conRolCliente_devuelve403() throws Exception {
		when(roomService.removeRoom(any())).thenReturn("Room removed");

		mvc.perform(delete(BASE + "/delete").contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON))
				.andExpect(status().isForbidden());
	}

	// ------------------------------------------------------------------- GET

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void available_fechasValidas_devuelveLasHabitacionesDelServicio() throws Exception {
		when(roomService.getAllAvailableRoomsByHotelId(eq(1L), any())).thenReturn(List.of(sampleRoom()));

		mvc.perform(get(BASE + "/get/available/1").contentType(MediaType.APPLICATION_JSON)
				.content(datesJson(LocalDate.now().plusDays(1), LocalDate.now().plusDays(3))))
				.andExpect(jsonPath("$[0].roomId").value(7));
	}

	// BUG-16: las consultas GET devuelven 302 FOUND en vez de 200 OK.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void available_fechasValidas_devuelve200() throws Exception {
		when(roomService.getAllAvailableRoomsByHotelId(eq(1L), any())).thenReturn(List.of(sampleRoom()));

		mvc.perform(get(BASE + "/get/available/1").contentType(MediaType.APPLICATION_JSON)
				.content(datesJson(LocalDate.now().plusDays(1), LocalDate.now().plusDays(3))))
				.andExpect(status().isOk());
	}

	// Partición inválida de DateRequest (@FutureOrPresent): check-in ayer.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void available_checkinAyer_devuelve400() throws Exception {
		mvc.perform(get(BASE + "/get/available/1").contentType(MediaType.APPLICATION_JSON)
				.content(datesJson(LocalDate.now().minusDays(1), LocalDate.now().plusDays(3))))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void available_sinFechas_devuelve400() throws Exception {
		mvc.perform(get(BASE + "/get/available/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void getAll_hotel_devuelveLasHabitacionesDelServicio() throws Exception {
		when(roomService.getAllRoomsByHotel()).thenReturn(List.of(sampleRoom(), sampleRoom()));

		mvc.perform(get(BASE + "/get/all")).andExpect(jsonPath("$.length()").value(2));
	}

	// BUG-16: idem en /get/all.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void getAll_hotel_devuelve200() throws Exception {
		when(roomService.getAllRoomsByHotel()).thenReturn(List.of(sampleRoom()));

		mvc.perform(get(BASE + "/get/all")).andExpect(status().isOk());
	}

	@Test
	void getAll_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/all")).andExpect(status().isUnauthorized());
	}
}
