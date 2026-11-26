package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.time.LocalDate;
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

import com.staywell.dto.request.DateRequest;
import com.staywell.dto.request.RoomRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.RoomResponse;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.RoomType;
import com.staywell.exception.HotelException;
import com.staywell.exception.RoomException;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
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
 * <li><b>update* / removeRoom</b>: habitación {del hotel autenticado (V), de otro hotel (I, BUG-32)}.</li>
 * <li><b>removeRoom</b>: credenciales {V, I}; id {numérico existente (V), numérico inexistente (I),
 * no numérico (I, BUG-34)}; reservas de la habitación {ninguna (V), solo CLOSED (V),
 * alguna BOOKED (I -> se marca no disponible)}.</li>
 * <li><b>getAllAvailableRoomsByHotelId</b>: hotel {existe (V), no existe (I)}; habitaciones disponibles
 * {0 (I), 1, varias (V)}; reservas pendientes {ninguna, en otras fechas (V), mismo check-in (V),
 * contenida en el rango pedido o que lo contiene (BUG-29), cuyo check-in coincide con el check-out
 * pedido pero de otra habitación (BUG-30)}; id de habitación {<=127 (V), >127 en otra instancia
 * (BUG-31)}; posición de la habitación excluida {penúltima (V), última o única (BUG-28)}.</li>
 * <li><b>getAllRoomsByHotel</b>: habitaciones del hotel {0 (I), 1 (V, frontera), varias (V)}.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class RoomServiceImplTest {

	private static final String HOTEL_EMAIL = "hotel@staywell.com";
	private static final String PASSWORD = "Secret1@";
	private static final long HOTEL_ID = 1L;
	private static final LocalDate BASE = LocalDate.now().plusDays(30);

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

	private static Reservation reservation(Room room, LocalDate checkIn, LocalDate checkOut,
			ReservationStatus status) {
		Reservation r = Reservation.builder().room(room).checkinDate(checkIn).checkoutDate(checkOut).status(status)
				.build();
		room.getReservations().add(r);
		return r;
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

	private List<Integer> availableNumbers(Hotel hotel, LocalDate checkIn, LocalDate checkOut) {
		return service.getAllAvailableRoomsByHotelId(hotel.getHotelId(), new DateRequest(checkIn, checkOut))
				.stream().map(RoomResponse::getRoomNumber).toList();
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


	@Test
	void removeRoom_credencialesIncorrectas_lanzaRoomException() {
		loggedHotel(false);

		assertThrows(RoomException.class, () -> service.removeRoom(update("5")));
	}

	@Test
	void removeRoom_credencialesIncorrectas_noBorra() {
		loggedHotel(false);

		ignoringException(() -> service.removeRoom(update("5")));

		verify(roomDao, never()).delete(any());
	}

	@Test
	void removeRoom_habitacionInexistente_lanzaRoomException() {
		loggedHotel(true);
		when(roomDao.findById(5L)).thenReturn(Optional.empty());

		assertThrows(RoomException.class, () -> service.removeRoom(update("5")));
	}

	// BUG-34: un id no numérico propaga NumberFormatException en vez de RoomException.
	@Tag("bug")
	@Test
	void removeRoom_idNoNumerico_lanzaRoomException() {
		loggedHotel(true);

		assertThrows(RoomException.class, () -> service.removeRoom(update("cinco")));
	}

	@Test
	void removeRoom_conReservaPendiente_lanzaRoomException() {
		Room room = room(5L, 10, true);
		reservation(room, BASE, BASE.plusDays(2), ReservationStatus.BOOKED);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		assertThrows(RoomException.class, () -> service.removeRoom(update("5")));
	}

	@Test
	void removeRoom_conReservaPendiente_marcaHabitacionNoDisponible() {
		Room room = room(5L, 10, true);
		reservation(room, BASE, BASE.plusDays(2), ReservationStatus.BOOKED);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		ignoringException(() -> service.removeRoom(update("5")));

		verify(roomDao).setAvailable(5L, false);
	}

	@Test
	void removeRoom_conReservaPendiente_noBorra() {
		Room room = room(5L, 10, true);
		reservation(room, BASE.minusDays(60), BASE.minusDays(58), ReservationStatus.CLOSED);
		reservation(room, BASE, BASE.plusDays(2), ReservationStatus.BOOKED);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		ignoringException(() -> service.removeRoom(update("5")));

		verify(roomDao, never()).delete(any());
	}

	@Test
	void removeRoom_sinReservas_borraHabitacion() {
		Room room = room(5L, 10, true);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		service.removeRoom(update("5"));

		verify(roomDao).delete(room);
	}

	@Test
	void removeRoom_sinReservas_devuelveMensajeDeExito() {
		Room room = room(5L, 10, true);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		assertEquals("Room removed successfully", service.removeRoom(update("5")));
	}

	@Test
	void removeRoom_sinReservas_quitaHabitacionDelHotel() {
		Room room = room(5L, 10, true);
		Hotel hotel = loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		service.removeRoom(update("5"));

		assertFalse(hotel.getRooms().contains(room));
	}

	@Test
	void removeRoom_soloReservasCerradas_borraHabitacion() {
		Room room = room(5L, 10, true);
		reservation(room, BASE.minusDays(60), BASE.minusDays(58), ReservationStatus.CLOSED);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		service.removeRoom(update("5"));

		verify(roomDao).delete(room);
	}

	@Test
	void removeRoom_soloReservasCerradas_desenlazaHabitacionDeLasReservas() {
		Room room = room(5L, 10, true);
		Reservation closed = reservation(room, BASE.minusDays(60), BASE.minusDays(58), ReservationStatus.CLOSED);
		loggedHotel(true, room);
		when(roomDao.findById(5L)).thenReturn(Optional.of(room));

		service.removeRoom(update("5"));

		assertNull(closed.getRoom());
	}

	// BUG-32: puede borrar una habitación de otro hotel.
	@Tag("bug")
	@Test
	void removeRoom_habitacionDeOtroHotel_noBorra() {
		loggedHotel(true, room(5L, 10, true));
		Room foreignRoom = room(99L, 10, true);
		// solo hotel -> habitación: con los dos sentidos el toString() de Lombok entra en bucle
		foreignRoom.setHotel(Hotel.builder().hotelId(2L).build());
		when(roomDao.findById(99L)).thenReturn(Optional.of(foreignRoom));

		ignoringException(() -> service.removeRoom(update("99")));

		verify(roomDao, never()).delete(any());
	}


	private Hotel storedHotel(List<Reservation> pending, Room... rooms) {
		Hotel hotel = hotel(rooms);
		when(hotelDao.findById(HOTEL_ID)).thenReturn(Optional.of(hotel));
		when(reservationDao.getPendingReservationsOfHotel(hotel)).thenReturn(pending);
		return hotel;
	}

	@Test
	void getAllAvailableRoomsByHotelId_hotelInexistente_lanzaHotelException() {
		when(hotelDao.findById(99L)).thenReturn(Optional.empty());
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		assertThrows(HotelException.class, () -> service.getAllAvailableRoomsByHotelId(99L, dates));
	}

	@Test
	void getAllAvailableRoomsByHotelId_hotelSinHabitaciones_lanzaRoomException() {
		storedHotel(List.of());
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		assertThrows(RoomException.class, () -> service.getAllAvailableRoomsByHotelId(HOTEL_ID, dates));
	}

	@Test
	void getAllAvailableRoomsByHotelId_ningunaDisponible_lanzaRoomException() {
		storedHotel(List.of(), room(1L, 10, false), room(2L, 11, false));
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		assertThrows(RoomException.class, () -> service.getAllAvailableRoomsByHotelId(HOTEL_ID, dates));
	}

	@Test
	void getAllAvailableRoomsByHotelId_unaDisponibleSinReservas_devuelveEsaHabitacion() {
		Hotel hotel = storedHotel(List.of(), room(1L, 10, true));

		assertEquals(List.of(10), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	@Test
	void getAllAvailableRoomsByHotelId_sinReservas_devuelveSoloLasDisponibles() {
		Hotel hotel = storedHotel(List.of(), room(1L, 10, true), room(2L, 11, false), room(3L, 12, true));

		assertEquals(List.of(10, 12), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	@Test
	void getAllAvailableRoomsByHotelId_reservaEnOtrasFechas_devuelveTodasLasDisponibles() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(a, BASE.plusDays(10), BASE.plusDays(12), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(10, 11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	/** Reserva que termina antes de las fechas pedidas. */
	@Test
	void getAllAvailableRoomsByHotelId_reservaAnteriorALasFechas_devuelveTodasLasDisponibles() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(a, BASE, BASE.plusDays(2), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(10, 11), availableNumbers(hotel, BASE.plusDays(5), BASE.plusDays(7)));
	}

	/** Mismo check-in que una reserva; la habitación excluida es la penúltima de la lista. */
	@Test
	void getAllAvailableRoomsByHotelId_reservaConMismoCheckin_excluyeHabitacionReservada() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(a, BASE, BASE.plusDays(3), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	// BUG-28: remove dentro del for-each -> ConcurrentModificationException.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_reservaSobreUltimaHabitacion_excluyeHabitacionReservada() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(b, BASE, BASE.plusDays(3), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(10), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	// BUG-28: debería lanzar RoomException, lanza ConcurrentModificationException.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_unicaHabitacionReservada_lanzaRoomException() {
		Room a = room(1L, 10, true);
		Reservation r = reservation(a, BASE, BASE.plusDays(3), ReservationStatus.BOOKED);
		storedHotel(List.of(r), a);
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		assertThrows(RoomException.class, () -> service.getAllAvailableRoomsByHotelId(HOTEL_ID, dates));
	}

	// BUG-29: no detecta una reserva que contiene las fechas pedidas.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_reservaQueContieneLasFechas_excluyeHabitacionReservada() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(a, BASE, BASE.plusDays(10), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(11), availableNumbers(hotel, BASE.plusDays(3), BASE.plusDays(5)));
	}

	// BUG-29: una reserva contenida dentro de las fechas pedidas tampoco se detecta.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_reservaContenidaEnLasFechas_excluyeHabitacionReservada() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Reservation r = reservation(a, BASE.plusDays(3), BASE.plusDays(5), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(11), availableNumbers(hotel, BASE, BASE.plusDays(10)));
	}

	// BUG-30: precedencia de && y || -> se quita una habitación libre.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_reservaDeOtraHabitacionQueEmpiezaAlSalir_devuelveTodasLasLibres() {
		Room a = room(1L, 10, true);
		Room b = room(2L, 11, true);
		Room other = room(3L, 12, false);
		Reservation r = reservation(other, BASE.plusDays(2), BASE.plusDays(4), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b, other);

		assertEquals(List.of(10, 11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	/** Id <= 127: el == funciona. */
	@Test
	void getAllAvailableRoomsByHotelId_idEnCacheLongEnOtraInstancia_excluyeHabitacionReservada() {
		Room a = room(Long.valueOf(127), 10, true);
		Room b = room(2L, 11, true);
		Room sameRoomOtherInstance = room(Long.valueOf(127), 10, true);
		Reservation r = reservation(sameRoomOtherInstance, BASE, BASE.plusDays(3), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	// BUG-31: compara Long con ==, falla con ids > 127.
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_idFueraCacheLongEnOtraInstancia_excluyeHabitacionReservada() {
		Room a = room(Long.valueOf(1000), 10, true);
		Room b = room(2L, 11, true);
		Room sameRoomOtherInstance = room(Long.valueOf(1000), 10, true);
		Reservation r = reservation(sameRoomOtherInstance, BASE, BASE.plusDays(3), ReservationStatus.BOOKED);
		Hotel hotel = storedHotel(List.of(r), a, b);

		assertEquals(List.of(11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}


	@Test
	void getAllRoomsByHotel_hotelAutenticadoNoExiste_lanzaHotelException() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());

		assertThrows(HotelException.class, () -> service.getAllRoomsByHotel());
	}

	@Test
	void getAllRoomsByHotel_sinHabitaciones_lanzaRoomException() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(hotel()));

		assertThrows(RoomException.class, () -> service.getAllRoomsByHotel());
	}

	@Test
	void getAllRoomsByHotel_unaHabitacion_devuelveListaDeUna() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(hotel(room(1L, 10, true))));

		assertEquals(1, service.getAllRoomsByHotel().size());
	}

	@Test
	void getAllRoomsByHotel_variasHabitaciones_devuelveTodasIncluidasNoDisponibles() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL))
				.thenReturn(Optional.of(hotel(room(1L, 10, true), room(2L, 11, false))));

		assertEquals(List.of(10, 11),
				service.getAllRoomsByHotel().stream().map(RoomResponse::getRoomNumber).toList());
	}
}
