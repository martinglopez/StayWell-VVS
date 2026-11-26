package com.staywell.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
import com.staywell.dto.Payment;
import com.staywell.dto.request.ReservationRequest;
import com.staywell.dto.response.ReservationResponse;
import com.staywell.enums.PaymentType;
import com.staywell.enums.ReservationStatus;
import com.staywell.exception.ReservationException;
import com.staywell.service.ReservationService;

/**
 * Tests de {@link ReservationController} con {@code @WebMvcTest} + MockMvc. El servicio es
 * un {@code @MockBean}; se importa {@link AppConfig} para que se aplique la cadena de
 * seguridad real (reglas por rol y filtros JWT). Técnica: prueba dinámica, funcional, de caja
 * negra sobre la capa web.
 *
 * <p>Particiones:
 * <ul>
 * <li>Autenticación: sin login (401) | con login.</li>
 * <li>Rol: el que corresponde al endpoint | otro rol (debería ser 403).</li>
 * <li>Resultado del servicio: correcto (2xx) | excepción de dominio (400 por
 *     {@code GlobalExceptionHandler}).</li>
 * <li>DTO {@code ReservationRequest}: checkin hoy (límite válido de {@code @FutureOrPresent}) |
 *     ayer (inválido); {@code noOfPerson} 1 (límite válido de {@code @Min(1)}) | 0 (inválido).</li>
 * </ul>
 */
@WebMvcTest(ReservationController.class)
@Import(AppConfig.class)
class ReservationControllerTest {

	private static final String BASE = "/staywell/reservations";
	private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd-MM-yyyy");

	@Autowired
	private MockMvc mvc;

	@MockBean
	private ReservationService reservationService;

	// ---------------------------------------------------------------- helpers

	private static String bookingJson(LocalDate checkIn, LocalDate checkOut, int persons) {
		return """
				{"checkinDate":"%s","checkoutDate":"%s","noOfPerson":%d,
				 "payment":{"paymentType":"UPI","txnId":"TXN-1"}}
				""".formatted(checkIn.format(DMY), checkOut.format(DMY), persons);
	}

	private static String validBookingJson() {
		return bookingJson(LocalDate.now().plusDays(1), LocalDate.now().plusDays(4), 2);
	}

	private static ReservationResponse sampleResponse() {
		return ReservationResponse.builder().reservationId(5L).customerName("Ana").roomNumber(101)
				.hotelName("Hotel Riazor").noOfPerson(2).status(ReservationStatus.BOOKED).build();
	}

	private void givenBookingSucceeds() {
		when(reservationService.createReservation(eq(7L), any(ReservationRequest.class))).thenReturn(sampleResponse());
	}

	// ------------------------------------------------------ POST /book/{roomId}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_clienteConDatosValidos_devuelve201() throws Exception {
		givenBookingSucceeds();

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(status().isCreated());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_clienteConDatosValidos_devuelveLaReservaCreada() throws Exception {
		givenBookingSucceeds();

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(jsonPath("$.reservationId").value(5));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_clienteConDatosValidos_pasaAlServicioLaHabitacionYLasFechas() throws Exception {
		LocalDate in = LocalDate.now().plusDays(1);
		LocalDate out = LocalDate.now().plusDays(4);

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(bookingJson(in, out, 2)));

		verify(reservationService).createReservation(7L,
				new ReservationRequest(in, out, 2, new Payment(PaymentType.UPI, "TXN-1")));
	}

	@Test
	void book_sinLogin_devuelve401() throws Exception {
		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(status().isUnauthorized());
	}

	// GlobalExceptionHandler traduce cualquier excepción de dominio a 400.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_servicioLanzaReservationException_devuelve400() throws Exception {
		when(reservationService.createReservation(eq(7L), any())).thenThrow(new ReservationException("Room not available"));

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_servicioLanzaReservationException_devuelveElMensajeEnElCuerpo() throws Exception {
		when(reservationService.createReservation(eq(7L), any())).thenThrow(new ReservationException("Room not available"));

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(jsonPath("$.message").value("Room not available"));
	}

	// Límite válido de @FutureOrPresent: check-in hoy.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_checkinHoy_devuelve201() throws Exception {
		givenBookingSucceeds();
		String json = bookingJson(LocalDate.now(), LocalDate.now().plusDays(2), 2);

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isCreated());
	}

	// Límite válido de @Min(1): una persona.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_unaPersona_devuelve201() throws Exception {
		givenBookingSucceeds();
		String json = bookingJson(LocalDate.now().plusDays(1), LocalDate.now().plusDays(4), 1);

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isCreated());
	}

	// BUG-07: ReservationController.createReservation recibe @RequestBody sin @Valid, así que
	// las restricciones del DTO (@FutureOrPresent, @Min(1), @Valid Payment) no se aplican nunca.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_checkinAyer_devuelve400() throws Exception {
		givenBookingSucceeds();
		String json = bookingJson(LocalDate.now().minusDays(1), LocalDate.now().plusDays(2), 2);

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest());
	}

	// BUG-07: noOfPerson = 0 viola @Min(1) y se acepta.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_ceroPersonas_devuelve400() throws Exception {
		givenBookingSucceeds();
		String json = bookingJson(LocalDate.now().plusDays(1), LocalDate.now().plusDays(4), 0);

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest());
	}

	// BUG-07: el pago sin txnId viola @NotBlank de Payment y se acepta.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void book_pagoSinTxnId_devuelve400() throws Exception {
		givenBookingSucceeds();
		String json = """
				{"checkinDate":"%s","checkoutDate":"%s","noOfPerson":2,"payment":{"paymentType":"UPI","txnId":" "}}
				""".formatted(LocalDate.now().plusDays(1).format(DMY), LocalDate.now().plusDays(4).format(DMY));

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest());
	}

	// BUG-14: AppConfig no restringe por rol /staywell/reservations/**: un HOTEL puede reservar.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void book_conRolHotel_devuelve403() throws Exception {
		givenBookingSucceeds();

		mvc.perform(post(BASE + "/book/7").contentType(MediaType.APPLICATION_JSON).content(validBookingJson()))
				.andExpect(status().isForbidden());
	}

	// --------------------------------------------- PUT /cancel/{reservationId}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void cancel_cliente_devuelve202() throws Exception {
		when(reservationService.cancelReservation(5L)).thenReturn("Reservation cancelled successfully");

		mvc.perform(put(BASE + "/cancel/5")).andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void cancel_cliente_devuelveElMensajeDelServicio() throws Exception {
		when(reservationService.cancelReservation(5L)).thenReturn("Reservation cancelled successfully");

		mvc.perform(put(BASE + "/cancel/5"))
				.andExpect(content().string("Reservation cancelled successfully"));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void cancel_servicioLanzaReservationException_devuelve400() throws Exception {
		when(reservationService.cancelReservation(5L)).thenThrow(new ReservationException("Reservation can't be cancelled now!"));

		mvc.perform(put(BASE + "/cancel/5")).andExpect(status().isBadRequest());
	}

	@Test
	void cancel_sinLogin_devuelve401() throws Exception {
		mvc.perform(put(BASE + "/cancel/5")).andExpect(status().isUnauthorized());
	}

	// BUG-14: un HOTEL puede cancelar reservas de clientes.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void cancel_conRolHotel_devuelve403() throws Exception {
		when(reservationService.cancelReservation(5L)).thenReturn("Reservation cancelled successfully");

		mvc.perform(put(BASE + "/cancel/5")).andExpect(status().isForbidden());
	}

	// ------------------------------------------------------- GET /get/by-hotel

	@Test
	@WithMockUser(roles = "HOTEL")
	void byHotel_hotel_devuelve200() throws Exception {
		when(reservationService.getAllReservationsOfHotel()).thenReturn(List.of(sampleResponse()));

		mvc.perform(get(BASE + "/get/by-hotel")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void byHotel_hotel_devuelveLaListaDelServicio() throws Exception {
		when(reservationService.getAllReservationsOfHotel()).thenReturn(List.of(sampleResponse(), sampleResponse()));

		mvc.perform(get(BASE + "/get/by-hotel")).andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	@WithMockUser(roles = "HOTEL")
	void byHotel_sinReservas_devuelve400() throws Exception {
		when(reservationService.getAllReservationsOfHotel()).thenThrow(new ReservationException("Reservations Not Found!"));

		mvc.perform(get(BASE + "/get/by-hotel")).andExpect(status().isBadRequest());
	}

	@Test
	void byHotel_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/by-hotel")).andExpect(status().isUnauthorized());
	}

	// BUG-14: un CUSTOMER puede pedir el listado de reservas de un hotel.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byHotel_conRolCliente_devuelve403() throws Exception {
		when(reservationService.getAllReservationsOfHotel()).thenReturn(List.of(sampleResponse()));

		mvc.perform(get(BASE + "/get/by-hotel")).andExpect(status().isForbidden());
	}

	// ---------------------------------------------------- GET /get/by-customer

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byCustomer_cliente_devuelve200() throws Exception {
		when(reservationService.getAllReservationsOfCustomer()).thenReturn(List.of(sampleResponse()));

		mvc.perform(get(BASE + "/get/by-customer")).andExpect(status().isOk());
	}

	// Derivado de PiTest: con solo comprobar el 200 sobrevivía el mutante "return null".
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byCustomer_cliente_devuelveLaListaDelServicio() throws Exception {
		when(reservationService.getAllReservationsOfCustomer()).thenReturn(List.of(sampleResponse()));

		mvc.perform(get(BASE + "/get/by-customer")).andExpect(jsonPath("$[0].reservationId").value(5));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byCustomer_sinReservas_devuelve400() throws Exception {
		when(reservationService.getAllReservationsOfCustomer()).thenThrow(new ReservationException("Reservations Not Found!"));

		mvc.perform(get(BASE + "/get/by-customer")).andExpect(status().isBadRequest());
	}

	@Test
	void byCustomer_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/by-customer")).andExpect(status().isUnauthorized());
	}

	// BUG-14: un HOTEL llega al endpoint de reservas del cliente.
	@Tag("bug")
	@Test
	@WithMockUser(roles = "HOTEL")
	void byCustomer_conRolHotel_devuelve403() throws Exception {
		when(reservationService.getAllReservationsOfCustomer()).thenReturn(List.of(sampleResponse()));

		mvc.perform(get(BASE + "/get/by-customer")).andExpect(status().isForbidden());
	}

	// ------------------------------------------------ GET /get/by-id/{id}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byId_existente_devuelve200() throws Exception {
		when(reservationService.getReservationById(5L)).thenReturn(sampleResponse());

		mvc.perform(get(BASE + "/get/by-id/5")).andExpect(status().isOk());
	}

	// Derivado de PiTest.
	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byId_existente_devuelveLaReserva() throws Exception {
		when(reservationService.getReservationById(5L)).thenReturn(sampleResponse());

		mvc.perform(get(BASE + "/get/by-id/5")).andExpect(jsonPath("$.hotelName").value("Hotel Riazor"));
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byId_inexistente_devuelve400() throws Exception {
		when(reservationService.getReservationById(5L)).thenThrow(new ReservationException("Reservation not found"));

		mvc.perform(get(BASE + "/get/by-id/5")).andExpect(status().isBadRequest());
	}

	@Test
	@WithMockUser(roles = "CUSTOMER")
	void byId_idNoNumerico_devuelve400() throws Exception {
		mvc.perform(get(BASE + "/get/by-id/abc")).andExpect(status().isBadRequest());
	}

	@Test
	void byId_sinLogin_devuelve401() throws Exception {
		mvc.perform(get(BASE + "/get/by-id/5")).andExpect(status().isUnauthorized());
	}
}
