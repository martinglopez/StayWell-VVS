package com.staywell.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.DateRequest;
import com.staywell.dto.request.RoomRequest;
import com.staywell.dto.response.RoomResponse;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.RoomType;
import com.staywell.exception.RoomException;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.service.impl.RoomServiceImpl;
import com.staywell.support.SecurityTestUtils;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tag;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;
import net.jqwik.api.constraints.UniqueElements;
import net.jqwik.api.lifecycle.AfterTry;

/**
 * Propiedades de {@link RoomServiceImpl} con jqwik (datos aleatorios + reducción del contraejemplo).
 *
 * <p>Propiedades:
 * <ul>
 * <li><b>addRoom</b>: un número de habitación ya existente en el hotel se rechaza siempre, sea cual sea
 * su valor (dominio 1..10000). jqwik reduce el contraejemplo a <b>128</b> (BUG-27). En el subdominio
 * 1..127 la propiedad se cumple, y un número no repetido se acepta siempre.</li>
 * <li><b>getAllAvailableRoomsByHotelId</b>, con hoteles, reservas y fechas aleatorias:
 * <ul>
 * <li><i>seguridad</i>: nunca devuelve una habitación no disponible ni una con una reserva que se
 * solape con las fechas pedidas (BUG-28, BUG-29);</li>
 * <li><i>completitud</i>: toda habitación disponible y sin solapamiento aparece en el resultado
 * (BUG-28, BUG-30);</li>
 * <li>sin reservas pendientes devuelve exactamente las habitaciones disponibles (se cumple).</li>
 * </ul>
 * Solapamiento: intervalos semiabiertos [checkIn, checkOut), es decir, el día de salida de una
 * reserva puede ser el de entrada de otra.</li>
 * </ul>
 */
class RoomServicePropertyTest {

	private static final String EMAIL = "hotel@staywell.com";
	private static final long HOTEL_ID = 1L;
	private static final LocalDate BASE = LocalDate.now().plusDays(10);

	@AfterTry
	void logout() {
		SecurityTestUtils.logout();
	}


	private static RoomServiceImpl serviceWithLoggedHotel(Hotel hotel, RoomDao roomDao) {
		PasswordEncoder encoder = mock(PasswordEncoder.class);
		HotelDao hotelDao = mock(HotelDao.class);
		when(encoder.matches(anyString(), any())).thenReturn(true);
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(hotel));
		SecurityTestUtils.loginAsHotel(EMAIL);
		return new RoomServiceImpl(encoder, hotelDao, roomDao, mock(ReservationDao.class));
	}

	private static Room room(long id, int number, boolean available) {
		return Room.builder().roomId(id).roomNumber(number).roomType(RoomType.AC).noOfPerson(2)
				.price(BigDecimal.valueOf(120)).available(available).reservations(new ArrayList<>()).build();
	}

	private static Hotel hotelWithRoomNumbers(List<Integer> numbers) {
		List<Room> rooms = new ArrayList<>();
		for (int i = 0; i < numbers.size(); i++) {
			rooms.add(room(i + 1, numbers.get(i), true));
		}
		return Hotel.builder().hotelId(HOTEL_ID).hotelEmail(EMAIL).password("x").name("H").rooms(rooms).build();
	}

	private static RoomRequest request(int number) {
		return new RoomRequest("Secret1@".toCharArray(), number, RoomType.AC, 2, BigDecimal.valueOf(150), true);
	}

	// BUG-27: contraejemplo mínimo 128.
	@Tag("bug")
	@Property
	void addRoom_numeroYaExistente_siempreSeRechaza(@ForAll @IntRange(min = 1, max = 10_000) int number) {
		RoomServiceImpl service = serviceWithLoggedHotel(hotelWithRoomNumbers(List.of(number)), mock(RoomDao.class));

		assertThrows(RoomException.class, () -> service.addRoom(request(number)));
	}

	@Property
	void addRoom_numeroYaExistenteEnCacheInteger_siempreSeRechaza(@ForAll @IntRange(min = 1, max = 127) int number) {
		RoomServiceImpl service = serviceWithLoggedHotel(hotelWithRoomNumbers(List.of(number)), mock(RoomDao.class));

		assertThrows(RoomException.class, () -> service.addRoom(request(number)));
	}

	@Property
	void addRoom_numeroNoRepetido_siempreSeAcepta(
			@ForAll @Size(max = 20) @UniqueElements List<@IntRange(min = 1, max = 10_000) Integer> existing,
			@ForAll @IntRange(min = 1, max = 10_000) int number) {
		Assume.that(!existing.contains(number));
		RoomServiceImpl service = serviceWithLoggedHotel(hotelWithRoomNumbers(existing), mock(RoomDao.class));

		assertEquals(number, service.addRoom(request(number)).getRoomNumber());
	}


	record GeneratedReservation(int roomIndex, int startOffset, int nights) {
	}

	record Scenario(List<Boolean> availability, List<GeneratedReservation> reservations, int requestOffset,
			int requestNights) {

		LocalDate checkIn() {
			return BASE.plusDays(requestOffset);
		}

		LocalDate checkOut() {
			return checkIn().plusDays(requestNights);
		}

		boolean overlaps(GeneratedReservation r) {
			LocalDate in = BASE.plusDays(r.startOffset());
			LocalDate out = in.plusDays(r.nights());
			return checkIn().isBefore(out) && in.isBefore(checkOut());
		}

		Set<Integer> expectedFreeNumbers() {
			Set<Integer> free = new java.util.TreeSet<>();
			for (int i = 0; i < availability.size(); i++) {
				final int index = i;
				boolean booked = reservations.stream().anyMatch(r -> r.roomIndex() == index && overlaps(r));
				if (availability.get(i) && !booked) {
					free.add(number(i));
				}
			}
			return free;
		}

		static int number(int index) {
			return 100 + index;
		}
	}

	@Provide
	Arbitrary<Scenario> scenarios() {
		Arbitrary<List<Boolean>> availability = Arbitraries.of(true, true, true, false).list().ofMinSize(1)
				.ofMaxSize(8);
		return availability.flatMap(avail -> {
			Arbitrary<GeneratedReservation> reservation = Combinators.combine(
					Arbitraries.integers().between(0, avail.size() - 1), Arbitraries.integers().between(0, 30),
					Arbitraries.integers().between(1, 7)).as(GeneratedReservation::new);
			return Combinators.combine(reservation.list().ofMaxSize(6), Arbitraries.integers().between(0, 30),
					Arbitraries.integers().between(1, 7)).as((res, off, nights) -> new Scenario(avail, res, off, nights));
		});
	}

	private static RoomServiceImpl serviceFor(Scenario s) {
		List<Room> rooms = new ArrayList<>();
		for (int i = 0; i < s.availability().size(); i++) {
			rooms.add(room(i + 1, Scenario.number(i), s.availability().get(i)));
		}
		Hotel hotel = Hotel.builder().hotelId(HOTEL_ID).name("H").rooms(rooms).build();
		List<Reservation> pending = new ArrayList<>();
		for (GeneratedReservation r : s.reservations()) {
			LocalDate in = BASE.plusDays(r.startOffset());
			pending.add(Reservation.builder().room(rooms.get(r.roomIndex())).checkinDate(in)
					.checkoutDate(in.plusDays(r.nights())).status(ReservationStatus.BOOKED).build());
		}
		HotelDao hotelDao = mock(HotelDao.class);
		ReservationDao reservationDao = mock(ReservationDao.class);
		when(hotelDao.findById(HOTEL_ID)).thenReturn(Optional.of(hotel));
		when(reservationDao.getPendingReservationsOfHotel(hotel)).thenReturn(pending);
		return new RoomServiceImpl(mock(PasswordEncoder.class), hotelDao, mock(RoomDao.class), reservationDao);
	}

	private static Set<Integer> returnedNumbers(Scenario s) {
		try {
			return serviceFor(s).getAllAvailableRoomsByHotelId(HOTEL_ID, new DateRequest(s.checkIn(), s.checkOut()))
					.stream().map(RoomResponse::getRoomNumber).collect(Collectors.toSet());
		} catch (RoomException noneAvailable) {
			return Set.of();
		}
	}

	// BUG-28 / BUG-29
	@Tag("bug")
	@Property
	void getAllAvailableRooms_nuncaDevuelveHabitacionNoDisponibleNiSolapada(@ForAll("scenarios") Scenario s) {
		Set<Integer> returned = returnedNumbers(s);

		assertTrue(s.expectedFreeNumbers().containsAll(returned),
				() -> "Devueltas " + returned + " pero solo están libres " + s.expectedFreeNumbers());
	}

	// BUG-28 / BUG-30
	@Tag("bug")
	@Property
	void getAllAvailableRooms_devuelveTodaHabitacionLibre(@ForAll("scenarios") Scenario s) {
		Set<Integer> returned = returnedNumbers(s);

		assertTrue(returned.containsAll(s.expectedFreeNumbers()),
				() -> "Devueltas " + returned + " pero deberían incluir " + s.expectedFreeNumbers());
	}

	@Property
	void getAllAvailableRooms_sinReservas_devuelveExactamenteLasDisponibles(@ForAll("scenarios") Scenario s) {
		Scenario withoutReservations = new Scenario(s.availability(), List.of(), s.requestOffset(),
				s.requestNights());

		assertEquals(withoutReservations.expectedFreeNumbers(), returnedNumbers(withoutReservations));
	}
}
