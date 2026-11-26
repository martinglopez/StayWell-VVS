package com.staywell.performance;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.DateRequest;
import com.staywell.dto.request.RoomRequest;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.RoomType;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.service.impl.RoomServiceImpl;
import com.staywell.support.SecurityTestUtils;

import etm.core.aggregation.Aggregate;

/**
 * Rendimiento de RoomServiceImpl a nivel de unidad (JETM + mocks) con 10, 100 y 1000 habitaciones
 * y reservas. Las reservas no coinciden con las fechas pedidas para no provocar el BUG-28.
 */
@Tag("performance")
class RoomServicePerformanceTest {

	private static final String EMAIL = "hotel@staywell.com";
	private static final LocalDate BASE = LocalDate.now().plusDays(10);
	private static final int WARMUP = 50;
	private static final int ITERATIONS = 200;

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	@AfterAll
	static void report() {
		JetmSupport.writeReport("RoomServicePerformanceTest");
	}

	private static Hotel hotelWithRoomsAndReservations(int n) {
		Hotel hotel = Hotel.builder().hotelId(1L).name("H").hotelEmail(EMAIL).password("x")
				.rooms(new ArrayList<>()).reservations(new ArrayList<>()).build();
		for (int i = 0; i < n; i++) {
			Room room = Room.builder().roomId((long) i + 1).roomNumber(i + 1).roomType(RoomType.AC).noOfPerson(2)
					.price(BigDecimal.valueOf(120)).available(true).hotel(hotel).reservations(new ArrayList<>())
					.build();
			LocalDate in = BASE.plusDays(100 + i % 30);
			Reservation r = Reservation.builder().room(room).hotel(hotel).checkinDate(in)
					.checkoutDate(in.plusDays(2)).status(ReservationStatus.BOOKED).build();
			room.getReservations().add(r);
			hotel.getRooms().add(room);
			hotel.getReservations().add(r);
		}
		return hotel;
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void getAllAvailableRoomsByHotelId_nHabitacionesYReservas_tiempoMedioDentroDelRequisito(int n) {
		Hotel hotel = hotelWithRoomsAndReservations(n);
		HotelDao hotelDao = mock(HotelDao.class);
		ReservationDao reservationDao = mock(ReservationDao.class);
		when(hotelDao.findById(1L)).thenReturn(Optional.of(hotel));
		when(reservationDao.getPendingReservationsOfHotel(hotel)).thenReturn(hotel.getReservations());
		RoomServiceImpl service = new RoomServiceImpl(mock(PasswordEncoder.class), hotelDao, mock(RoomDao.class),
				reservationDao);
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		Aggregate result = JetmSupport.measure("unit.RoomService.getAllAvailableRoomsByHotelId[n=" + n + "]",
				WARMUP, ITERATIONS, () -> () -> service.getAllAvailableRoomsByHotelId(1L, dates));

		assertTrue(result.getAverage() < PerformanceRequirements.UNIT_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void addRoom_hotelConNHabitaciones_tiempoMedioDentroDelRequisito(int n) {
		HotelDao hotelDao = mock(HotelDao.class);
		PasswordEncoder encoder = mock(PasswordEncoder.class);
		when(encoder.matches(anyString(), any())).thenReturn(true);
		RoomServiceImpl service = new RoomServiceImpl(encoder, hotelDao, mock(RoomDao.class),
				mock(ReservationDao.class));
		SecurityTestUtils.loginAsHotel(EMAIL);
		RoomRequest request = new RoomRequest("Secret1@".toCharArray(), n + 1, RoomType.AC, 2,
				BigDecimal.valueOf(150), true);

		Aggregate result = JetmSupport.measure("unit.RoomService.addRoom[n=" + n + "]", WARMUP, ITERATIONS, () -> {
			Hotel hotel = hotelWithRoomsAndReservations(n);
			when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(hotel));
			return () -> service.addRoom(request);
		});

		assertTrue(result.getAverage() < PerformanceRequirements.UNIT_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}
}
