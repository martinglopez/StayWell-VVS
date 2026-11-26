package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.RoomRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.RoomResponse;
import com.staywell.enums.RoomType;
import com.staywell.exception.HotelException;
import com.staywell.exception.RoomException;
import com.staywell.model.Hotel;
import com.staywell.model.Room;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.support.SecurityTestUtils;
/**
 * Pruebas de unidad de {@link RoomServiceImpl} (caja negra, con mocks de los DAO y del PasswordEncoder).
 *
 * <p>Clases de equivalencia y valores frontera por método:
 * <ul>
 * <li><b>addRoom</b>: hotel autenticado {existe (V), no existe (I)}; credenciales {correctas (V),
 * incorrectas (I)}; número de habitación {libre (V), duplicado dentro de la caché de Integer
 * 1 y 127 (I, frontera), duplicado fuera de la caché 128 y 1000 (I, frontera, BUG-27)}.</li>
 * <li><b>updateRoomType</b>: credenciales {V, I}; campo {AC, NON_AC (V); "SUITE", "ac" (I, BUG-34)}.</li>
 * <li><b>updateNoOfPerson</b>: campo {1 (V, frontera mínima de RoomRequest), 4 (V); 0 y -1
 * (I, frontera, BUG-33); "abc", "2.5" no parseables (I, BUG-34)}.</li>
 * <li><b>updatePrice</b>: campo {100 (V, frontera mínima de RoomRequest), 100.50 (V); 99.99 y -1
 * (I, frontera, BUG-33); "abc" no parseable (I, BUG-34)}.</li>
 * <li><b>updateAvailable</b>: campo {"true", "false", "TRUE" (V); "yes", "1", "abc" (I, BUG-35)}.</li>
 * <li><b>update*</b>: habitación {del hotel autenticado (V), de otro hotel (I, BUG-32)}.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class RoomServiceImplTest {

	private static final String HOTEL_EMAIL = "hotel@staywell.com";
	private static final String PASSWORD = "Secret1@";
	private static final long HOTEL_ID = 1L;

	@Mock
	PasswordEncoder passwordEncoder;
	@Mock
	HotelDao hotelDao;
	@Mock
	RoomDao roomDao;
	@Mock
	ReservationDao reservationDao;
	@InjectMocks
	RoomServiceImpl service;

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}


	private static Hotel hotel(Room... rooms) {
		Hotel hotel = Hotel.builder().hotelId(HOTEL_ID).name("Hotel Atlantico").hotelEmail(HOTEL_EMAIL)
				.password("{bcrypt}x").rooms(new ArrayList<>(List.of(rooms))).build();
		for (Room room : rooms) {
			room.setHotel(hotel);
		}
		return hotel;
	}

	private static Room room(Long id, Integer number, boolean available) {
		return Room.builder().roomId(id).roomNumber(number).roomType(RoomType.AC).noOfPerson(2)
				.price(BigDecimal.valueOf(120)).available(available).reservations(new ArrayList<>()).build();
	}

	private Hotel loggedHotel(boolean credentialsOk, Room... rooms) {
		Hotel hotel = hotel(rooms);
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(hotel));
		when(passwordEncoder.matches(anyString(), any())).thenReturn(credentialsOk);
		return hotel;
	}

	private static RoomRequest roomRequest(int number) {
		return new RoomRequest(PASSWORD.toCharArray(), number, RoomType.NON_AC, 3, BigDecimal.valueOf(150), true);
	}

	private static UpdateRequest update(String field) {
		return new UpdateRequest(field, PASSWORD.toCharArray());
	}

	private static void ignoringException(Runnable action) {
		try {
			action.run();
		} catch (RuntimeException expected) {
			// se ignora
		}
	}


	@Test
	void addRoom_hotelAutenticadoNoExiste_lanzaHotelException() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());

		assertThrows(HotelException.class, () -> service.addRoom(roomRequest(10)));
	}

	@Test
	void addRoom_credencialesIncorrectas_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.addRoom(roomRequest(10)));
	}

	@Test
	void addRoom_credencialesIncorrectas_noGuarda() {
		loggedHotel(false);

		ignoringException(() -> service.addRoom(roomRequest(10)));

		verify(roomDao, never()).save(any());
	}

	/** Frontera: 127, último valor de la caché de Integer. */
	@ParameterizedTest
	@ValueSource(ints = { 1, 127 })
	void addRoom_numeroDuplicadoEnCacheInteger_lanzaRoomException(int number) {
		loggedHotel(true, room(5L, number, true));

		assertThrows(RoomException.class, () -> service.addRoom(roomRequest(number)));
	}

	@Test
	void addRoom_numeroDuplicado_noGuarda() {
		loggedHotel(true, room(5L, 12, true));

		ignoringException(() -> service.addRoom(roomRequest(12)));

		verify(roomDao, never()).save(any());
	}

	// BUG-27: compara Integer con ==, falla a partir de 128.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(ints = { 128, 1000 })
	void addRoom_numeroDuplicadoFueraCacheInteger_lanzaRoomException(int number) {
		loggedHotel(true, room(5L, number, true));

		assertThrows(RoomException.class, () -> service.addRoom(roomRequest(number)));
	}

	private Room addValidRoomAndCaptureSaved(Hotel hotel) {
		service.addRoom(roomRequest(11));
		ArgumentCaptor<Room> captor = ArgumentCaptor.forClass(Room.class);
		verify(roomDao).save(captor.capture());
		return captor.getValue();
	}

	@Test
	void addRoom_numeroLibre_guardaHabitacionConElNumeroPedido() {
		Hotel hotel = loggedHotel(true, room(5L, 10, true));

		assertEquals(11, addValidRoomAndCaptureSaved(hotel).getRoomNumber());
	}

	@Test
	void addRoom_numeroLibre_enlazaHabitacionConHotel() {
		Hotel hotel = loggedHotel(true, room(5L, 10, true));

		assertSame(hotel, addValidRoomAndCaptureSaved(hotel).getHotel());
	}

	@Test
	void addRoom_numeroLibre_anadeHabitacionALaListaDelHotel() {
		Hotel hotel = loggedHotel(true, room(5L, 10, true));

		Room saved = addValidRoomAndCaptureSaved(hotel);

		assertTrue(hotel.getRooms().contains(saved));
	}

	@Test
	void addRoom_hotelSinHabitaciones_devuelveRespuestaConLosDatosPedidos() {
		loggedHotel(true);
		RoomResponse expected = new RoomResponse(null, 1, RoomType.NON_AC, 3, BigDecimal.valueOf(150), true);

		assertEquals(expected, service.addRoom(roomRequest(1)));
	}


	@Test
	void updateRoomType_credencialesIncorrectas_lanzaRoomException() {
		loggedHotel(false);

		assertThrows(RoomException.class, () -> service.updateRoomType(update("AC"), 5L));
	}

	@Test
	void updateRoomType_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateRoomType(update("AC"), 5L));

		verify(roomDao, never()).setRoomType(anyLong(), any());
	}

	@ParameterizedTest
	@ValueSource(strings = { "AC", "NON_AC" })
	void updateRoomType_tipoValido_actualizaTipo(String type) {
		loggedHotel(true, room(5L, 10, true));

		service.updateRoomType(update(type), 5L);

		verify(roomDao).setRoomType(5L, RoomType.valueOf(type));
	}

	@Test
	void updateRoomType_tipoValido_devuelveMensajeDeExito() {
		loggedHotel(true, room(5L, 10, true));

		assertEquals("Updated Room Type to AC", service.updateRoomType(update("AC"), 5L));
	}

	// BUG-34: un valor que no pertenece al enum propaga IllegalArgumentException en vez de RoomException.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "SUITE", "ac" })
	void updateRoomType_tipoInexistente_lanzaRoomException(String type) {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updateRoomType(update(type), 5L));
	}


	@Test
	void updateNoOfPerson_credencialesIncorrectas_lanzaRoomException() {
		loggedHotel(false);

		assertThrows(RoomException.class, () -> service.updateNoOfPerson(update("2"), 5L));
	}

	@Test
	void updateNoOfPerson_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateNoOfPerson(update("2"), 5L));

		verify(roomDao, never()).setNoOfPerson(anyLong(), anyInt());
	}

	/** 1 es la frontera mínima válida (@Min(1) en RoomRequest). */
	@ParameterizedTest
	@ValueSource(ints = { 1, 4 })
	void updateNoOfPerson_valorValido_actualizaNumeroDePersonas(int persons) {
		loggedHotel(true, room(5L, 10, true));

		service.updateNoOfPerson(update(String.valueOf(persons)), 5L);

		verify(roomDao).setNoOfPerson(5L, persons);
	}

	@Test
	void updateNoOfPerson_valorValido_devuelveMensajeDeExito() {
		loggedHotel(true, room(5L, 10, true));

		assertEquals("Updated number of person allowed per Room to 4", service.updateNoOfPerson(update("4"), 5L));
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc", "2.5", "" })
	void updateNoOfPerson_valorNoNumerico_noActualiza(String value) {
		loggedHotel(true, room(5L, 10, true));

		ignoringException(() -> service.updateNoOfPerson(update(value), 5L));

		verify(roomDao, never()).setNoOfPerson(anyLong(), anyInt());
	}

	// BUG-33: acepta 0 y negativos.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "0", "-1" })
	void updateNoOfPerson_valorPorDebajoDelMinimo_lanzaRoomException(String value) {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updateNoOfPerson(update(value), 5L));
	}

	// BUG-34: un valor no numérico propaga NumberFormatException en vez de RoomException.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "abc", "2.5", "" })
	void updateNoOfPerson_valorNoNumerico_lanzaRoomException(String value) {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updateNoOfPerson(update(value), 5L));
	}


	@Test
	void updatePrice_credencialesIncorrectas_lanzaRoomException() {
		loggedHotel(false);

		assertThrows(RoomException.class, () -> service.updatePrice(update("150"), 5L));
	}

	@Test
	void updatePrice_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updatePrice(update("150"), 5L));

		verify(roomDao, never()).setPrice(anyLong(), any());
	}

	/** 100 es la frontera mínima válida (@Min(100) en RoomRequest). */
	@ParameterizedTest
	@CsvSource({ "100, 100.0", "100.50, 100.5", "2500, 2500.0" })
	void updatePrice_valorValido_actualizaPrecio(String value, String expected) {
		loggedHotel(true, room(5L, 10, true));

		service.updatePrice(update(value), 5L);

		verify(roomDao).setPrice(5L, new BigDecimal(expected));
	}

	@Test
	void updatePrice_valorValido_devuelveMensajeDeExito() {
		loggedHotel(true, room(5L, 10, true));

		assertEquals("Updated Room Price to 150", service.updatePrice(update("150"), 5L));
	}

	@Test
	void updatePrice_valorNoNumerico_noActualiza() {
		loggedHotel(true, room(5L, 10, true));

		ignoringException(() -> service.updatePrice(update("abc"), 5L));

		verify(roomDao, never()).setPrice(anyLong(), any());
	}

	// BUG-33: acepta precios menores que 100.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "99.99", "-1" })
	void updatePrice_valorPorDebajoDelMinimo_lanzaRoomException(String value) {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updatePrice(update(value), 5L));
	}

	// BUG-34: un precio no numérico propaga NumberFormatException en vez de RoomException.
	@Tag("bug")
	@Test
	void updatePrice_valorNoNumerico_lanzaRoomException() {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updatePrice(update("abc"), 5L));
	}

	// BUG-32: puede cambiar el precio de una habitación de otro hotel.
	@Tag("bug")
	@Test
	void updatePrice_habitacionDeOtroHotel_noActualiza() {
		loggedHotel(true, room(5L, 10, true));
		long foreignRoomId = 99L;

		ignoringException(() -> service.updatePrice(update("150"), foreignRoomId));

		verify(roomDao, never()).setPrice(anyLong(), any());
	}


	@Test
	void updateAvailable_credencialesIncorrectas_lanzaRoomException() {
		loggedHotel(false);

		assertThrows(RoomException.class, () -> service.updateAvailable(update("true"), 5L));
	}

	@Test
	void updateAvailable_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateAvailable(update("true"), 5L));

		verify(roomDao, never()).setAvailable(anyLong(), anyBoolean());
	}

	@ParameterizedTest
	@CsvSource({ "true, true", "false, false", "TRUE, true" })
	void updateAvailable_valorBooleano_actualizaDisponibilidad(String value, boolean expected) {
		loggedHotel(true, room(5L, 10, true));

		service.updateAvailable(update(value), 5L);

		verify(roomDao).setAvailable(5L, expected);
	}

	@Test
	void updateAvailable_valorBooleano_devuelveMensajeDeExito() {
		loggedHotel(true, room(5L, 10, true));

		assertEquals("Updated Room's availability to false", service.updateAvailable(update("false"), 5L));
	}

	// BUG-35: Boolean.valueOf convierte cualquier texto distinto de "true" en false.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "yes", "1", "abc" })
	void updateAvailable_valorNoBooleano_lanzaRoomException(String value) {
		loggedHotel(true, room(5L, 10, true));

		assertThrows(RoomException.class, () -> service.updateAvailable(update(value), 5L));
	}
}
