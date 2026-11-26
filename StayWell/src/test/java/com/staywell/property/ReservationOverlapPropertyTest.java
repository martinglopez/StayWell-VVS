package com.staywell.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.staywell.dto.Payment;
import com.staywell.dto.request.ReservationRequest;
import com.staywell.enums.PaymentType;
import com.staywell.enums.ReservationStatus;
import com.staywell.exception.ReservationException;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.service.impl.ReservationServiceImpl;
import com.staywell.support.SecurityTestUtils;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Assume;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tag;
import net.jqwik.api.lifecycle.AfterTry;
import net.jqwik.api.lifecycle.BeforeTry;
import net.jqwik.api.statistics.Statistics;

/**
 * Propiedades (jqwik) de {@link ReservationServiceImpl#createReservation} sobre el
 * solapamiento de fechas. Técnica: prueba dinámica, funcional, de caja negra, con
 * generación aleatoria de datos (property-based testing).
 *
 * <p><b>Oráculo independiente.</b> Una reserva ocupa el intervalo semiabierto
 * [checkin, checkout): el día de salida queda libre para el siguiente huésped. Dos
 * reservas [a, b) y [c, d) de la misma habitación chocan si y solo si
 * {@code c < b && a < d}. Esta regla se implementa aquí ({@link Stay#overlaps}) sin
 * reutilizar las comparaciones de {@code createReservation}; si se reutilizasen, el
 * test sería tautológico y nunca encontraría el fallo.
 *
 * <p><b>Generador.</b> {@link #stays()} produce estancias de 1 a 15 noches que empiezan
 * entre 1 y 40 días a partir de hoy (siempre fechas futuras, como exige el DTO). Los
 * rangos son pequeños a propósito para que haya muchos pares solapados, contiguos y con
 * el mismo día de entrada; {@code Statistics} muestra la distribución en el informe.
 *
 * <p>Propiedad principal: {@code createReservation} rechaza <b>exactamente</b> los
 * intervalos que se solapan con la reserva existente (ni más ni menos). Se separa en sus
 * dos mitades para localizar el fallo: "no rechaza de más" se cumple; "no acepta de
 * menos" falla por BUG-05.
 */
class ReservationOverlapPropertyTest {

	private static final String EMAIL = "ana@staywell.com";
	private static final Long ROOM_ID = 7L;

	private ReservationDao reservationDao;
	private ReservationServiceImpl service;
	private Room room;

	/** Estancia [checkin, checkout) expresada en días a partir de hoy. */
	record Stay(int checkin, int checkout) {

		boolean overlaps(Stay other) {
			return other.checkin < this.checkout && this.checkin < other.checkout;
		}

		@Override
		public String toString() {
			return "[" + checkin + ", " + checkout + ")";
		}
	}

	@BeforeTry
	void setUp() {
		reservationDao = mock(ReservationDao.class);
		RoomDao roomDao = mock(RoomDao.class);
		CustomerDao customerDao = mock(CustomerDao.class);
		service = new ReservationServiceImpl(reservationDao, customerDao, mock(HotelDao.class), roomDao);

		Hotel hotel = Hotel.builder().hotelId(1L).name("Hotel Riazor")
				.rooms(new ArrayList<>()).reservations(new ArrayList<>()).build();
		room = Room.builder().roomId(ROOM_ID).roomNumber(101).noOfPerson(2).price(BigDecimal.valueOf(80))
				.available(true).hotel(hotel).reservations(new ArrayList<>()).build();
		Customer customer = Customer.builder().customerId(1L).name("Ana").email(EMAIL)
				.reservations(new ArrayList<>()).build();

		SecurityTestUtils.loginAsCustomer(EMAIL);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
		when(roomDao.findById(ROOM_ID)).thenReturn(Optional.of(room));
	}

	@AfterTry
	void tearDown() {
		SecurityTestUtils.logout();
	}

	// -------------------------------------------------------------- generador

	@Provide
	Arbitrary<Stay> stays() {
		Arbitrary<Integer> start = Arbitraries.integers().between(1, 40);
		Arbitrary<Integer> nights = Arbitraries.integers().between(1, 15);
		return Combinators.combine(start, nights).as((in, n) -> new Stay(in, in + n));
	}

	// ---------------------------------------------------------------- helpers

	private static LocalDate day(int offset) {
		return LocalDate.now().plusDays(offset);
	}

	private void givenExistingBooking(Stay existing) {
		Reservation r = Reservation.builder().reservationId(99L)
				.checkinDate(day(existing.checkin())).checkoutDate(day(existing.checkout()))
				.noOfPerson(2).status(ReservationStatus.BOOKED).room(room).build();
		when(reservationDao.findByRoomAndStatus(room, ReservationStatus.BOOKED)).thenReturn(List.of(r));
	}

	/** Intenta reservar la estancia y devuelve si el servicio la rechazó por falta de disponibilidad. */
	private boolean isRejected(Stay stay) {
		ReservationRequest request = new ReservationRequest(day(stay.checkin()), day(stay.checkout()), 2,
				new Payment(PaymentType.UPI, "TXN-1"));
		try {
			service.createReservation(ROOM_ID, request);
			return false;
		} catch (ReservationException e) {
			return true;
		}
	}

	private static String classify(Stay existing, Stay requested) {
		if (requested.checkin() == existing.checkin()) {
			return "mismo checkin";
		}
		if (requested.checkout() == existing.checkin() || requested.checkin() == existing.checkout()) {
			return "contiguas (frontera)";
		}
		return existing.overlaps(requested) ? "solapadas" : "disjuntas";
	}

	// ------------------------------------------------------------ propiedades

	// BUG-05: la propiedad completa ("se rechaza <=> se solapa") falla. jqwik reduce
	// (shrinking) el contraejemplo a uno mínimo, p. ej. existente [2, 3) y nueva [1, 3):
	// la nueva contiene la noche de la existente pero se acepta porque no coincide el día
	// de entrada.
	@Tag("bug")
	@Property(tries = 1000)
	void createReservation_dosEstanciasCualesquiera_seRechazaSiYSoloSiSeSolapan(
			@ForAll("stays") Stay existing, @ForAll("stays") Stay requested) {
		Statistics.collect(classify(existing, requested));
		givenExistingBooking(existing);

		assertEquals(existing.overlaps(requested), isRejected(requested));
	}

	// Mitad "ni más": nunca se rechaza una estancia que no se solapa (incluye las
	// fronteras de contigüidad: salir el día que entra la otra y viceversa).
	@Property(tries = 1000)
	void createReservation_estanciasQueNoSeSolapan_nuncaSeRechazan(
			@ForAll("stays") Stay existing, @ForAll("stays") Stay requested) {
		Assume.that(!existing.overlaps(requested));
		Statistics.collect(classify(existing, requested));
		givenExistingBooking(existing);

		assertFalse(isRejected(requested));
	}

	// BUG-05, mitad "ni menos": toda estancia solapada debería rechazarse, y no ocurre.
	@Tag("bug")
	@Property(tries = 1000)
	void createReservation_estanciasQueSeSolapan_siempreSeRechazan(
			@ForAll("stays") Stay existing, @ForAll("stays") Stay requested) {
		Assume.that(existing.overlaps(requested));
		Statistics.collect(classify(existing, requested));
		givenExistingBooking(existing);

		assertTrue(isRejected(requested));
	}

	// Subconjunto que el código sí detecta: mismo día de entrada, cualquier duración.
	@Property(tries = 500)
	void createReservation_mismoDiaDeEntrada_siempreSeRechaza(
			@ForAll("stays") Stay existing, @ForAll("stays") Stay requested) {
		Stay sameCheckin = new Stay(existing.checkin(), existing.checkin() + (requested.checkout() - requested.checkin()));
		givenExistingBooking(existing);

		assertTrue(isRejected(sameCheckin));
	}

	// Caso base: si la habitación no tiene reservas, cualquier estancia válida se acepta.
	@Property(tries = 200)
	void createReservation_habitacionSinReservas_nuncaSeRechaza(@ForAll("stays") Stay requested) {
		when(reservationDao.findByRoomAndStatus(room, ReservationStatus.BOOKED)).thenReturn(List.of());

		assertFalse(isRejected(requested));
	}
}
