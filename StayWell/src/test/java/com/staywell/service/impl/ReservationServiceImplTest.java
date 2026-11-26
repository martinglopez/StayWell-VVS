package com.staywell.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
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

import com.staywell.dto.Payment;
import com.staywell.dto.request.ReservationRequest;
import com.staywell.dto.response.ReservationResponse;
import com.staywell.enums.PaymentType;
import com.staywell.enums.ReservationStatus;
import com.staywell.exception.CustomerException;
import com.staywell.exception.HotelException;
import com.staywell.exception.ReservationException;
import com.staywell.exception.RoomException;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.support.SecurityTestUtils;

/**
 * Tests unitarios de {@link ReservationServiceImpl} (JUnit 5 + Mockito).
 * Técnica: prueba dinámica, funcional, de caja negra; casos diseñados por
 * partición de equivalencia y análisis de valores límite.
 *
 * <p>Las fechas de {@code createReservation} son relativas a {@code BASE}
 * (hoy + 30 días). La reserva existente ocupa [d(10), d(15)): el día de
 * checkout queda libre para el siguiente huésped.
 *
 * <ul>
 * <li><b>createReservation</b>
 *   <ul>
 *   <li>Habitación: existe (válida) | no existe (inválida).</li>
 *   <li>Fechas nuevas frente a la existente: disjunta antes (3-6) |
 *       contigua antes, checkout = checkin existente (5-10, límite) |
 *       mismo checkin (10-x) | dentro (12-14) | termina dentro (8-12) |
 *       la contiene (8-20) | primera noche = última noche existente (14-18, límite) |
 *       contigua después, checkin = checkout existente (15-18, límite) |
 *       disjunta después (20-25).</li>
 *   <li>Habitación disponible: sí | no.</li>
 *   <li>Personas frente a la capacidad (2): igual (límite) | capacidad + 1 (límite) | muy por encima.</li>
 *   <li>Orden de las fechas: checkout posterior | igual al checkin (límite) | anterior.</li>
 *   <li>Cliente autenticado: existe en BD | no existe.</li>
 *   </ul></li>
 * <li><b>cancelReservation</b>
 *   <ul>
 *   <li>Reserva: existe | no existe.</li>
 *   <li>Check-in respecto a hoy: ayer | hoy (límite) | mañana (límite).</li>
 *   <li>Propietario: el cliente autenticado | otro cliente.</li>
 *   </ul></li>
 * <li><b>getAllReservationsOfHotel / OfCustomer</b>: lista vacía | no vacía; usuario autenticado existe | no existe.</li>
 * <li><b>getReservationById</b>: existe | no existe.</li>
 * </ul>
 *
 * <p>Un único assert (o un {@code verify}) por test. Los tests {@code @Tag("bug")}
 * afirman el comportamiento correcto y fallan mientras el defecto exista
 * (ver {@code BUGS.md}); se ejecutan con
 * {@code mvn test -Dgroups=bug -DexcludedTestGroups=none}.
 */
@ExtendWith(MockitoExtension.class)
class ReservationServiceImplTest {

	private static final String CUSTOMER_EMAIL = "ana@staywell.com";
	private static final String HOTEL_EMAIL = "riazor@staywell.com";
	private static final String GHOST_EMAIL = "fantasma@staywell.com";
	private static final Long ROOM_ID = 7L;
	private static final Long RESERVATION_ID = 5L;
	private static final LocalDate BASE = LocalDate.now().plusDays(30);

	@Mock
	private ReservationDao reservationDao;
	@Mock
	private CustomerDao customerDao;
	@Mock
	private HotelDao hotelDao;
	@Mock
	private RoomDao roomDao;

	@InjectMocks
	private ReservationServiceImpl service;

	private Hotel hotel;
	private Room room;
	private Customer customer;
	private Customer otherCustomer;

	@BeforeEach
	void setUp() {
		hotel = Hotel.builder()
				.hotelId(1L).name("Hotel Riazor").hotelEmail(HOTEL_EMAIL)
				.rooms(new ArrayList<>()).reservations(new ArrayList<>())
				.build();
		room = Room.builder()
				.roomId(ROOM_ID).roomNumber(101).noOfPerson(2).price(BigDecimal.valueOf(80))
				.available(true).hotel(hotel).reservations(new ArrayList<>())
				.build();
		hotel.getRooms().add(room);
		customer = Customer.builder()
				.customerId(1L).name("Ana").email(CUSTOMER_EMAIL).reservations(new ArrayList<>())
				.build();
		otherCustomer = Customer.builder()
				.customerId(2L).name("Brais").email("brais@staywell.com").reservations(new ArrayList<>())
				.build();
	}

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	// ---------------------------------------------------------------- helpers

	private static LocalDate d(int days) {
		return BASE.plusDays(days);
	}

	private static ReservationRequest request(LocalDate checkIn, LocalDate checkOut) {
		return new ReservationRequest(checkIn, checkOut, 2, new Payment(PaymentType.UPI, "TXN-1"));
	}

	private void givenLoggedCustomer() {
		SecurityTestUtils.loginAsCustomer(CUSTOMER_EMAIL);
		when(customerDao.findByEmail(CUSTOMER_EMAIL)).thenReturn(Optional.of(customer));
	}

	private void givenLoggedHotel() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(hotel));
	}

	private void givenRoomWithBookings(Reservation... booked) {
		when(roomDao.findById(ROOM_ID)).thenReturn(Optional.of(room));
		when(reservationDao.findByRoomAndStatus(room, ReservationStatus.BOOKED)).thenReturn(List.of(booked));
	}

	/** Reserva ya existente, de otro cliente, en [d(10), d(15)). */
	private Reservation existingBooking() {
		return Reservation.builder()
				.reservationId(99L).checkinDate(d(10)).checkoutDate(d(15)).noOfPerson(2)
				.status(ReservationStatus.BOOKED).room(room).hotel(hotel).customer(otherCustomer)
				.build();
	}

	/** Reserva de 3 noches enlazada en las listas de la habitación, el hotel y su propietario. */
	private Reservation linkedReservation(Long id, LocalDate checkIn, Customer owner) {
		Reservation r = Reservation.builder()
				.reservationId(id).checkinDate(checkIn).checkoutDate(checkIn.plusDays(3)).noOfPerson(2)
				.payment(new Payment(PaymentType.CREDITCARD, "TXN-" + id))
				.status(ReservationStatus.BOOKED).room(room).hotel(hotel).customer(owner)
				.build();
		room.getReservations().add(r);
		hotel.getReservations().add(r);
		owner.getReservations().add(r);
		return r;
	}

	/** Respuesta que el servicio debería construir para una reserva (oráculo independiente). */
	private static ReservationResponse responseOf(Reservation r) {
		return ReservationResponse.builder()
				.reservationId(r.getReservationId())
				.customerName(r.getCustomer().getName())
				.roomNumber(r.getRoom().getRoomNumber())
				.hotelName(r.getHotel().getName())
				.checkinDate(r.getCheckinDate()).checkoutDate(r.getCheckoutDate())
				.noOfPerson(r.getNoOfPerson()).payment(r.getPayment()).status(r.getStatus())
				.build();
	}

	/** Hace una reserva correcta sin reservas previas y devuelve la entidad que se guardó. */
	private Reservation bookAndCaptureSaved(ReservationRequest req) {
		givenLoggedCustomer();
		givenRoomWithBookings();
		service.createReservation(ROOM_ID, req);
		ArgumentCaptor<Reservation> captor = ArgumentCaptor.forClass(Reservation.class);
		verify(reservationDao).save(captor.capture());
		return captor.getValue();
	}

	private void givenOwnReservationWithCheckin(LocalDate checkIn) {
		givenLoggedCustomer();
		Reservation r = linkedReservation(RESERVATION_ID, checkIn, customer);
		when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.of(r));
	}

	// ------------------------------------------------------ createReservation

	@Nested
	class CreateReservation {

		// Partición válida: habitación existe, sin reservas previas.
		@Test
		void createReservation_sinReservasPrevias_guardaLosDatosDeLaPeticionConEstadoBooked() {
			ReservationRequest req = request(d(1), d(4));

			Reservation saved = bookAndCaptureSaved(req);

			assertThat(saved)
					.extracting(Reservation::getCheckinDate, Reservation::getCheckoutDate,
							Reservation::getNoOfPerson, Reservation::getPayment, Reservation::getStatus)
					.containsExactly(d(1), d(4), 2, req.getPayment(), ReservationStatus.BOOKED);
		}

		@Test
		void createReservation_correcta_enlazaLaReservaConLaHabitacion() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertSame(room, saved.getRoom());
		}

		@Test
		void createReservation_correcta_enlazaLaReservaConElHotel() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertSame(hotel, saved.getHotel());
		}

		@Test
		void createReservation_correcta_enlazaLaReservaConElCliente() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertSame(customer, saved.getCustomer());
		}

		@Test
		void createReservation_correcta_anadeLaReservaALaListaDeLaHabitacion() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertEquals(List.of(saved), room.getReservations());
		}

		@Test
		void createReservation_correcta_anadeLaReservaALaListaDelHotel() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertEquals(List.of(saved), hotel.getReservations());
		}

		@Test
		void createReservation_correcta_anadeLaReservaALaListaDelCliente() {
			Reservation saved = bookAndCaptureSaved(request(d(1), d(4)));

			assertEquals(List.of(saved), customer.getReservations());
		}

		@Test
		void createReservation_correcta_devuelveRespuestaConLosDatosDeLaReserva() {
			givenLoggedCustomer();
			givenRoomWithBookings();
			ReservationRequest req = request(d(1), d(4));

			ReservationResponse res = service.createReservation(ROOM_ID, req);

			assertEquals(ReservationResponse.builder()
					.customerName("Ana").roomNumber(101).hotelName("Hotel Riazor")
					.checkinDate(d(1)).checkoutDate(d(4)).noOfPerson(2)
					.payment(req.getPayment()).status(ReservationStatus.BOOKED)
					.build(), res);
		}

		@Test
		void createReservation_correcta_cierraAntesLasReservasCaducadasDelHotel() {
			givenLoggedCustomer();
			givenRoomWithBookings();

			service.createReservation(ROOM_ID, request(d(1), d(4)));

			verify(reservationDao).updateReservationStatus(hotel);
		}

		// Partición inválida: la habitación no existe.
		@Test
		void createReservation_habitacionInexistente_lanzaRoomException() {
			givenLoggedCustomer();
			when(roomDao.findById(ROOM_ID)).thenReturn(Optional.empty());

			assertThatThrownBy(() -> service.createReservation(ROOM_ID, request(d(1), d(4))))
					.isInstanceOf(RoomException.class)
					.hasMessage("Room Not Found With Id : " + ROOM_ID);
		}

		@Test
		void createReservation_habitacionInexistente_noGuardaNada() {
			givenLoggedCustomer();
			when(roomDao.findById(ROOM_ID)).thenReturn(Optional.empty());

			catchThrowable(() -> service.createReservation(ROOM_ID, request(d(1), d(4))));

			verify(reservationDao, never()).save(any());
		}

		// Particiones válidas de fechas: no hay solapamiento (incluye las dos fronteras de contigüidad).
		@ParameterizedTest(name = "nueva [{0}, {1}) frente a existente [10, 15) -> se acepta")
		@CsvSource({
				"3, 6",   // disjunta antes
				"5, 10",  // límite: sale el mismo día que entra la existente
				"15, 18", // límite: entra el mismo día que sale la existente
				"20, 25"  // disjunta después
		})
		void createReservation_fechasSinSolapamiento_guardaLaReserva(int in, int out) {
			givenLoggedCustomer();
			givenRoomWithBookings(existingBooking());

			service.createReservation(ROOM_ID, request(d(in), d(out)));

			verify(reservationDao).save(any(Reservation.class));
		}

		// Partición inválida que el código sí detecta: coincide el día de entrada.
		@ParameterizedTest(name = "nueva [{0}, {1}) con el mismo checkin que la existente -> se rechaza")
		@CsvSource({ "10, 12", "10, 15", "10, 20" })
		void createReservation_mismoCheckinQueReservaExistente_lanzaReservationException(int in, int out) {
			givenLoggedCustomer();
			givenRoomWithBookings(existingBooking());

			assertThrows(ReservationException.class,
					() -> service.createReservation(ROOM_ID, request(d(in), d(out))));
		}

		@ParameterizedTest(name = "nueva [{0}, {1}) con el mismo checkin que la existente -> no se guarda")
		@CsvSource({ "10, 12", "10, 15", "10, 20" })
		void createReservation_mismoCheckinQueReservaExistente_noGuardaNada(int in, int out) {
			givenLoggedCustomer();
			givenRoomWithBookings(existingBooking());

			catchThrowable(() -> service.createReservation(ROOM_ID, request(d(in), d(out))));

			verify(reservationDao, never()).save(any());
		}

		// BUG-05: ReservationServiceImpl:56-62. checkOut se asigna con getCheckinDate() en vez de
		// getCheckoutDate(), y las cuatro comparaciones usan r.getCheckinDate() en ambos extremos,
		// así que "isAfter(x) && isBefore(x)" nunca es cierto: solo se detecta el solapamiento
		// cuando coincide exactamente el día de entrada. Se aceptan reservas solapadas.
		@Tag("bug")
		@ParameterizedTest(name = "nueva [{0}, {1}) se solapa con existente [10, 15) -> debería rechazarse")
		@CsvSource({
				"12, 14", // empieza y termina dentro
				"12, 20", // empieza dentro y termina fuera (ejemplo del enunciado: 10-15 vs 12-20)
				"8, 12",  // empieza antes y termina dentro
				"8, 20",  // la contiene por completo
				"14, 18"  // límite: su primera noche es la última de la existente
		})
		void createReservation_fechasSolapadas_lanzaReservationException(int in, int out) {
			givenLoggedCustomer();
			givenRoomWithBookings(existingBooking());

			assertThrows(ReservationException.class,
					() -> service.createReservation(ROOM_ID, request(d(in), d(out))));
		}

		// BUG-06: ReservationServiceImpl:159. getCurrentLoggedInCustomer hace Optional.get() sin
		// comprobar: si el email autenticado no está en BD se lanza NoSuchElementException en vez
		// de una excepción de dominio (mismo patrón que en CustomerServiceImpl).
		@Tag("bug")
		@Test
		void createReservation_clienteAutenticadoInexistente_lanzaCustomerException() {
			SecurityTestUtils.loginAsCustomer(GHOST_EMAIL);
			when(customerDao.findByEmail(GHOST_EMAIL)).thenReturn(Optional.empty());

			assertThrows(CustomerException.class,
					() -> service.createReservation(ROOM_ID, request(d(1), d(4))));
		}

		// BUG-08: createReservation no comprueba room.getAvailable(). RoomServiceImpl.removeRoom
		// marca la habitación como no disponible "for future bookings", pero se sigue reservando.
		@Tag("bug")
		@Test
		void createReservation_habitacionNoDisponible_lanzaRoomException() {
			room.setAvailable(false);
			givenLoggedCustomer();
			givenRoomWithBookings();

			assertThrows(RoomException.class, () -> service.createReservation(ROOM_ID, request(d(1), d(4))));
		}

		// Frontera válida de la capacidad: exactamente noOfPerson de la habitación.
		@Test
		void createReservation_personasIgualACapacidad_guardaLaReserva() {
			givenLoggedCustomer();
			givenRoomWithBookings();
			ReservationRequest req = new ReservationRequest(d(1), d(4), 2, new Payment(PaymentType.UPI, "TXN-1"));

			service.createReservation(ROOM_ID, req);

			verify(reservationDao).save(any(Reservation.class));
		}

		// BUG-09: createReservation no compara noOfPerson con la capacidad de la habitación
		// (Room.noOfPerson = 2): se aceptan reservas para más personas de las que caben.
		@Tag("bug")
		@ParameterizedTest(name = "{0} personas en una habitación de 2 -> debería rechazarse")
		@ValueSource(ints = { 3, 10 }) // 3 = límite (capacidad + 1)
		void createReservation_masPersonasQueLaCapacidad_lanzaReservationException(int persons) {
			givenLoggedCustomer();
			givenRoomWithBookings();
			ReservationRequest req = new ReservationRequest(d(1), d(4), persons, new Payment(PaymentType.UPI, "TXN-1"));

			assertThrows(ReservationException.class, () -> service.createReservation(ROOM_ID, req));
		}

		// BUG-10: createReservation no comprueba que el checkout sea posterior al checkin:
		// se guardan reservas de cero noches o con las fechas invertidas.
		@Tag("bug")
		@ParameterizedTest(name = "checkin d({0}), checkout d({1}) -> debería rechazarse")
		@CsvSource({
				"4, 4", // límite: cero noches
				"4, 1"  // checkout anterior al checkin
		})
		void createReservation_checkoutNoPosteriorAlCheckin_lanzaReservationException(int in, int out) {
			givenLoggedCustomer();
			givenRoomWithBookings();

			assertThrows(ReservationException.class,
					() -> service.createReservation(ROOM_ID, request(d(in), d(out))));
		}
	}

	// ------------------------------------------------------ cancelReservation

	@Nested
	class CancelReservation {

		// Partición inválida: la reserva no existe.
		@Test
		void cancelReservation_reservaInexistente_lanzaReservationException() {
			givenLoggedCustomer();
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.empty());

			assertThatThrownBy(() -> service.cancelReservation(RESERVATION_ID))
					.isInstanceOf(ReservationException.class)
					.hasMessage("Reservation not found with reservation id : " + RESERVATION_ID);
		}

		@Test
		void cancelReservation_reservaInexistente_noBorraNada() {
			givenLoggedCustomer();
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.empty());

			catchThrowable(() -> service.cancelReservation(RESERVATION_ID));

			verify(reservationDao, never()).delete(any());
		}

		// Partición inválida: check-in ya pasado (ayer) o frontera (hoy).
		@ParameterizedTest(name = "check-in hoy{0} días -> no se puede cancelar")
		@ValueSource(ints = { -1, 0 }) // ayer | hoy (límite)
		void cancelReservation_checkinHoyOAnterior_lanzaReservationException(int offset) {
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(offset));

			assertThatThrownBy(() -> service.cancelReservation(RESERVATION_ID))
					.isInstanceOf(ReservationException.class)
					.hasMessage("Reservation can't be cancelled now!");
		}

		@ParameterizedTest(name = "check-in hoy{0} días -> no se borra")
		@ValueSource(ints = { -1, 0 })
		void cancelReservation_checkinHoyOAnterior_noBorraLaReserva(int offset) {
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(offset));

			catchThrowable(() -> service.cancelReservation(RESERVATION_ID));

			verify(reservationDao, never()).delete(any());
		}

		@ParameterizedTest(name = "check-in hoy{0} días -> la reserva sigue en la habitación")
		@ValueSource(ints = { -1, 0 })
		void cancelReservation_checkinHoyOAnterior_mantieneLaReservaEnLaHabitacion(int offset) {
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(offset));
			List<Reservation> before = List.copyOf(room.getReservations());

			catchThrowable(() -> service.cancelReservation(RESERVATION_ID));

			assertEquals(before, room.getReservations());
		}

		// Partición válida, frontera: check-in mañana (primer día en que se puede cancelar).
		@Test
		void cancelReservation_checkinManana_devuelveMensajeDeConfirmacion() {
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(1));

			String msg = service.cancelReservation(RESERVATION_ID);

			assertEquals("Reservation cancelled successfully", msg);
		}

		@Test
		void cancelReservation_checkinManana_borraLaReserva() {
			givenLoggedCustomer();
			Reservation r = linkedReservation(RESERVATION_ID, LocalDate.now().plusDays(1), customer);
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.of(r));

			service.cancelReservation(RESERVATION_ID);

			verify(reservationDao).delete(r);
		}

		// Desenlace: se quita SOLO la reserva cancelada; otra reserva del mismo cliente se conserva.
		@Test
		void cancelReservation_checkinManana_laQuitaSoloDeLaHabitacion() {
			Reservation keep = linkedReservation(4L, LocalDate.now().plusDays(10), customer);
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(1));

			service.cancelReservation(RESERVATION_ID);

			assertEquals(List.of(keep), room.getReservations());
		}

		@Test
		void cancelReservation_checkinManana_laQuitaSoloDelHotel() {
			Reservation keep = linkedReservation(4L, LocalDate.now().plusDays(10), customer);
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(1));

			service.cancelReservation(RESERVATION_ID);

			assertEquals(List.of(keep), hotel.getReservations());
		}

		@Test
		void cancelReservation_checkinManana_laQuitaSoloDelCliente() {
			Reservation keep = linkedReservation(4L, LocalDate.now().plusDays(10), customer);
			givenOwnReservationWithCheckin(LocalDate.now().plusDays(1));

			service.cancelReservation(RESERVATION_ID);

			assertEquals(List.of(keep), customer.getReservations());
		}

		// BUG-11: cancelReservation no comprueba que la reserva pertenezca al cliente autenticado:
		// cualquier cliente puede cancelar reservas ajenas conociendo su id.
		@Tag("bug")
		@Test
		void cancelReservation_reservaDeOtroCliente_lanzaReservationException() {
			givenLoggedCustomer();
			Reservation ajena = linkedReservation(RESERVATION_ID, LocalDate.now().plusDays(1), otherCustomer);
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.of(ajena));

			assertThrows(ReservationException.class, () -> service.cancelReservation(RESERVATION_ID));
		}

		// BUG-06 (mismo defecto, otro método): cliente autenticado que no está en BD.
		@Tag("bug")
		@Test
		void cancelReservation_clienteAutenticadoInexistente_lanzaCustomerException() {
			SecurityTestUtils.loginAsCustomer(GHOST_EMAIL);
			when(customerDao.findByEmail(GHOST_EMAIL)).thenReturn(Optional.empty());

			assertThrows(CustomerException.class, () -> service.cancelReservation(RESERVATION_ID));
		}
	}

	// ---------------------------------------------------------- consultas

	@Nested
	class Queries {

		@Test
		void getAllReservationsOfHotel_sinReservas_lanzaReservationException() {
			givenLoggedHotel();
			when(reservationDao.findByHotel(hotel)).thenReturn(List.of());

			assertThatThrownBy(() -> service.getAllReservationsOfHotel())
					.isInstanceOf(ReservationException.class)
					.hasMessage("Reservations Not Found!");
		}

		@Test
		void getAllReservationsOfHotel_conReservas_devuelveUnaRespuestaPorReservaEnOrden() {
			givenLoggedHotel();
			Reservation r1 = linkedReservation(4L, d(1), customer);
			Reservation r2 = linkedReservation(RESERVATION_ID, d(8), otherCustomer);
			when(reservationDao.findByHotel(hotel)).thenReturn(List.of(r1, r2));

			List<ReservationResponse> res = service.getAllReservationsOfHotel();

			assertEquals(List.of(responseOf(r1), responseOf(r2)), res);
		}

		// BUG-06 (mismo defecto en getCurrentLoggedInHotel, ReservationServiceImpl:154):
		// Optional.get() sin comprobar -> NoSuchElementException en vez de HotelException.
		@Tag("bug")
		@Test
		void getAllReservationsOfHotel_hotelAutenticadoInexistente_lanzaHotelException() {
			SecurityTestUtils.loginAsHotel(GHOST_EMAIL);
			when(hotelDao.findByHotelEmail(GHOST_EMAIL)).thenReturn(Optional.empty());

			assertThrows(HotelException.class, () -> service.getAllReservationsOfHotel());
		}

		@Test
		void getAllReservationsOfCustomer_sinReservas_lanzaReservationException() {
			givenLoggedCustomer();
			when(reservationDao.findByCustomer(customer)).thenReturn(List.of());

			assertThatThrownBy(() -> service.getAllReservationsOfCustomer())
					.isInstanceOf(ReservationException.class)
					.hasMessage("Reservations Not Found!");
		}

		@Test
		void getAllReservationsOfCustomer_conReservas_devuelveUnaRespuestaPorReservaEnOrden() {
			givenLoggedCustomer();
			Reservation r1 = linkedReservation(4L, d(1), customer);
			Reservation r2 = linkedReservation(RESERVATION_ID, d(8), customer);
			when(reservationDao.findByCustomer(customer)).thenReturn(List.of(r1, r2));

			List<ReservationResponse> res = service.getAllReservationsOfCustomer();

			assertEquals(List.of(responseOf(r1), responseOf(r2)), res);
		}

		@Test
		void getReservationById_existente_devuelveTodosLosCampos() {
			Reservation r = linkedReservation(RESERVATION_ID, d(2), customer);
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.of(r));

			ReservationResponse res = service.getReservationById(RESERVATION_ID);

			assertEquals(ReservationResponse.builder()
					.reservationId(RESERVATION_ID).customerName("Ana").roomNumber(101).hotelName("Hotel Riazor")
					.checkinDate(d(2)).checkoutDate(d(5)).noOfPerson(2)
					.payment(r.getPayment()).status(ReservationStatus.BOOKED)
					.build(), res);
		}

		@Test
		void getReservationById_inexistente_lanzaReservationException() {
			when(reservationDao.findById(RESERVATION_ID)).thenReturn(Optional.empty());

			assertThatThrownBy(() -> service.getReservationById(RESERVATION_ID))
					.isInstanceOf(ReservationException.class)
					.hasMessage("Reservation not found with reservation id: " + RESERVATION_ID);
		}
	}
}
