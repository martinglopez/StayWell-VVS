package com.staywell.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.dto.request.DateRequest;
import com.staywell.dto.request.RoomRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.RoomResponse;
import com.staywell.enums.HotelType;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.Role;
import com.staywell.enums.RoomType;
import com.staywell.exception.RoomException;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.RoomDao;
import com.staywell.service.RoomService;
import com.staywell.service.impl.RoomServiceImpl;
import com.staywell.support.SecurityTestUtils;

/**
 * Pruebas de integración de {@link RoomServiceImpl} con los repositorios JPA reales sobre H2.
 *
 * <p>Comprueban la cooperación servicio -> DAO -> base de datos: el enlace hotel-habitación tras
 * {@code addRoom}, las actualizaciones {@code @Modifying}, el borrado y la consulta
 * {@code getPendingReservationsOfHotel} (que usa {@code CURDATE()}) dentro de
 * {@code getAllAvailableRoomsByHotelId}.
 *
 * <p>Escenarios (partición): alta {número libre, duplicado <=127, duplicado >=128 (BUG-27)};
 * borrado {sin reservas, con reserva BOOKED}; disponibilidad {reserva en otras fechas,
 * reserva ya finalizada (no pendiente), reserva que contiene las fechas pedidas (BUG-29)}.
 */
@DataJpaTest
@ActiveProfiles("test")
@Import({ RoomServiceImpl.class, RoomServiceIntegrationTest.EncoderConfig.class })
class RoomServiceIntegrationTest {

	@TestConfiguration
	static class EncoderConfig {
		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder(4);
		}
	}

	private static final String EMAIL = "hotel@staywell.com";
	private static final String PASSWORD = "Secret1@";
	private static final LocalDate BASE = LocalDate.now().plusDays(30);

	@Autowired
	RoomService service;
	@Autowired
	RoomDao roomDao;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	TestEntityManager em;

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	private Hotel persistHotel() {
		Hotel hotel = Hotel.builder().name("Atlantico").hotelEmail(EMAIL).password(passwordEncoder.encode(PASSWORD))
				.hotelType(HotelType.HOTEL).role(Role.ROLE_HOTEL)
				.address(new Address("Rua Real 1", "Coruna", "Galicia", "15001", "Spain")).build();
		em.persist(hotel);
		return hotel;
	}

	private Room persistRoom(Hotel hotel, int number) {
		Room room = Room.builder().roomNumber(number).roomType(RoomType.AC).noOfPerson(2)
				.price(BigDecimal.valueOf(120)).available(true).hotel(hotel).build();
		em.persist(room);
		return room;
	}

	private void persistReservation(Hotel hotel, Room room, LocalDate in, LocalDate out, ReservationStatus st) {
		em.persist(Reservation.builder().hotel(hotel).room(room).checkinDate(in).checkoutDate(out).noOfPerson(2)
				.status(st).build());
	}

	private void flushAndClear() {
		em.flush();
		em.clear();
	}

	private static RoomRequest roomRequest(int number) {
		return new RoomRequest(PASSWORD.toCharArray(), number, RoomType.NON_AC, 3, BigDecimal.valueOf(150), true);
	}

	private static UpdateRequest update(String field) {
		return new UpdateRequest(field, PASSWORD.toCharArray());
	}

	private List<Integer> availableNumbers(Hotel hotel, LocalDate in, LocalDate out) {
		return service.getAllAvailableRoomsByHotelId(hotel.getHotelId(), new DateRequest(in, out)).stream()
				.map(RoomResponse::getRoomNumber).sorted().toList();
	}


	@Test
	void addRoom_numeroLibre_quedaPersistidaEnlazadaAlHotel() {
		Hotel hotel = persistHotel();
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		Long roomId = service.addRoom(roomRequest(101)).getRoomId();
		flushAndClear();

		assertEquals(hotel.getHotelId(), roomDao.findById(roomId).orElseThrow().getHotel().getHotelId());
	}

	@ParameterizedTest
	@ValueSource(ints = { 1, 127 })
	void addRoom_numeroDuplicadoEnCacheInteger_lanzaRoomException(int number) {
		persistRoom(persistHotel(), number);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		assertThrows(RoomException.class, () -> service.addRoom(roomRequest(number)));
	}

	// BUG-27: con datos de la BD el == falla a partir de 128.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(ints = { 128, 305 })
	void addRoom_numeroDuplicadoFueraCacheInteger_lanzaRoomException(int number) {
		persistRoom(persistHotel(), number);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		assertThrows(RoomException.class, () -> service.addRoom(roomRequest(number)));
	}


	@Test
	void updatePrice_valorValido_persisteNuevoPrecio() {
		Room room = persistRoom(persistHotel(), 10);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		service.updatePrice(update("180.5"), room.getRoomId());
		flushAndClear();

		assertEquals(0, new BigDecimal("180.5").compareTo(roomDao.findById(room.getRoomId()).orElseThrow().getPrice()));
	}

	@Test
	void removeRoom_sinReservas_desapareceDeLaBaseDeDatos() {
		Room room = persistRoom(persistHotel(), 10);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		service.removeRoom(update(room.getRoomId().toString()));
		flushAndClear();

		assertTrue(roomDao.findById(room.getRoomId()).isEmpty());
	}

	// Se lee dentro de la transacción del test, antes del rollback: ver BUG-47 en
	// RoomServiceTransactionIntegrationTest.
	@Test
	void removeRoom_conReservaPendiente_quedaPersistidaComoNoDisponible() {
		Hotel hotel = persistHotel();
		Room room = persistRoom(hotel, 10);
		persistReservation(hotel, room, BASE, BASE.plusDays(2), ReservationStatus.BOOKED);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		try {
			service.removeRoom(update(room.getRoomId().toString()));
		} catch (RoomException expected) {
			// se ignora
		}
		flushAndClear();

		assertFalse(roomDao.findById(room.getRoomId()).orElseThrow().getAvailable());
	}


	@Test
	void getAllAvailableRoomsByHotelId_reservaEnOtrasFechas_devuelveTodas() {
		Hotel hotel = persistHotel();
		Room a = persistRoom(hotel, 10);
		persistRoom(hotel, 11);
		persistReservation(hotel, a, BASE.plusDays(10), BASE.plusDays(12), ReservationStatus.BOOKED);
		flushAndClear();

		assertEquals(List.of(10, 11), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}

	/** Reserva con checkout ayer: ya no es pendiente. */
	@Test
	void getAllAvailableRoomsByHotelId_reservaFinalizadaConMismoCheckin_noExcluyeLaHabitacion() {
		Hotel hotel = persistHotel();
		Room a = persistRoom(hotel, 10);
		LocalDate yesterday = LocalDate.now().minusDays(1);
		persistReservation(hotel, a, yesterday.minusDays(2), yesterday, ReservationStatus.CLOSED);
		flushAndClear();

		assertEquals(List.of(10), availableNumbers(hotel, yesterday.minusDays(2), yesterday));
	}

	// BUG-29
	@Tag("bug")
	@Test
	void getAllAvailableRoomsByHotelId_reservaQueContieneLasFechas_excluyeHabitacionReservada() {
		Hotel hotel = persistHotel();
		Room a = persistRoom(hotel, 10);
		persistRoom(hotel, 11);
		persistReservation(hotel, a, BASE, BASE.plusDays(10), ReservationStatus.BOOKED);
		flushAndClear();

		assertEquals(List.of(11), availableNumbers(hotel, BASE.plusDays(3), BASE.plusDays(5)));
	}

	@Test
	void getAllRoomsByHotel_dosHabitacionesPersistidas_devuelveAmbas() {
		Hotel hotel = persistHotel();
		persistRoom(hotel, 10);
		persistRoom(hotel, 11);
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		assertEquals(2, service.getAllRoomsByHotel().size());
	}

	@Test
	void getAllRoomsByHotel_hotelSinHabitaciones_lanzaRoomException() {
		persistHotel();
		flushAndClear();
		SecurityTestUtils.loginAsHotel(EMAIL);

		assertThrows(RoomException.class, () -> service.getAllRoomsByHotel());
	}

	@Test
	void getAllAvailableRoomsByHotelId_habitacionMarcadaNoDisponible_noSeDevuelve() {
		Hotel hotel = persistHotel();
		persistRoom(hotel, 10);
		Room b = persistRoom(hotel, 11);
		b.setAvailable(false);
		flushAndClear();

		assertEquals(List.of(10), availableNumbers(hotel, BASE, BASE.plusDays(2)));
	}
}
