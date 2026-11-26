package com.staywell.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.enums.HotelType;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.Role;
import com.staywell.model.Address;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;

/**
 * updateReservationStatus depende de CURDATE() (funcion propia de MySQL);
 * aqui se comprueba que H2 en MODE=MySQL la soporta y que el filtro
 * checkoutDate < CURDATE() respeta la frontera: una reserva que hace checkout
 * HOY no se cierra (solo las estrictamente anteriores a hoy).
 */
@DataJpaTest
@ActiveProfiles("test")
class ReservationDaoTest {

	@Autowired
	private ReservationDao reservationDao;
	@Autowired
	private TestEntityManager entityManager;

	private Hotel hotel;
	private Room room;
	private Customer customer;

	@Test
	void findByCustomer_devuelveSoloLasReservasDeEseCliente() {
		setUpBaseEntities();
		Customer otroCliente = persistCustomer("otro@staywell.com");
		persistReservation(customer, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);
		persistReservation(otroCliente, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);

		List<Reservation> result = reservationDao.findByCustomer(customer);

		assertThat(result).extracting(Reservation::getCustomer).containsExactly(customer);
	}

	@Test
	void updateReservationStatus_checkoutAnteriorAHoy_laCierra() {
		setUpBaseEntities();
		Reservation reservation = persistReservation(customer, LocalDate.now().minusDays(5),
				LocalDate.now().minusDays(1), ReservationStatus.BOOKED);

		reservationDao.updateReservationStatus(hotel);
		entityManager.flush();
		entityManager.clear();

		Reservation actualizada = entityManager.find(Reservation.class, reservation.getReservationId());
		assertThat(actualizada.getStatus()).isEqualTo(ReservationStatus.CLOSED);
	}

	@Test
	void updateReservationStatus_checkoutHoy_noLaCierra() {
		setUpBaseEntities();
		Reservation reservation = persistReservation(customer, LocalDate.now().minusDays(2), LocalDate.now(),
				ReservationStatus.BOOKED);

		reservationDao.updateReservationStatus(hotel);
		entityManager.flush();
		entityManager.clear();

		Reservation actualizada = entityManager.find(Reservation.class, reservation.getReservationId());
		assertThat(actualizada.getStatus()).isEqualTo(ReservationStatus.BOOKED);
	}

	@Test
	void getPendingReservationsOfHotel_checkoutHoyOFuturo_seConsideraPendiente() {
		setUpBaseEntities();
		persistReservation(customer, LocalDate.now().minusDays(1), LocalDate.now(), ReservationStatus.BOOKED);

		List<Reservation> result = reservationDao.getPendingReservationsOfHotel(hotel);

		assertThat(result).hasSize(1);
	}

	@Test
	void getPendingReservationsOfHotel_checkoutAyer_noSeConsideraPendiente() {
		setUpBaseEntities();
		persistReservation(customer, LocalDate.now().minusDays(3), LocalDate.now().minusDays(1),
				ReservationStatus.BOOKED);

		List<Reservation> result = reservationDao.getPendingReservationsOfHotel(hotel);

		assertThat(result).isEmpty();
	}

	@Test
	void findByRoomAndStatus_filtraPorHabitacionYEstado() {
		setUpBaseEntities();
		persistReservation(customer, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);
		persistReservation(customer, LocalDate.now().minusDays(5), LocalDate.now().minusDays(4),
				ReservationStatus.CLOSED);

		List<Reservation> result = reservationDao.findByRoomAndStatus(room, ReservationStatus.BOOKED);

		assertThat(result).extracting(Reservation::getStatus).containsExactly(ReservationStatus.BOOKED);
	}

	@Test
	void findByHotel_devuelveLasReservasDeEseHotel() {
		setUpBaseEntities();
		persistReservation(customer, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);

		List<Reservation> result = reservationDao.findByHotel(hotel);

		assertThat(result).hasSize(1);
	}

	@Test
	void findByHotelAndCustomer_filtraPorAmbosCampos() {
		setUpBaseEntities();
		Customer otroCliente = persistCustomer("otro2@staywell.com");
		persistReservation(customer, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);
		persistReservation(otroCliente, LocalDate.now(), LocalDate.now().plusDays(1), ReservationStatus.BOOKED);

		List<Reservation> result = reservationDao.findByHotelAndCustomer(hotel, customer);

		assertThat(result).extracting(Reservation::getCustomer).containsExactly(customer);
	}

	private void setUpBaseEntities() {
		hotel = new Hotel();
		hotel.setName("Hotel");
		hotel.setHotelEmail("reservation-dao@staywell.com");
		hotel.setPassword("hash");
		hotel.setHotelType(HotelType.HOTEL);
		hotel.setAddress(new Address("Calle Falsa 123", "Coruna", "Galicia", "15001", "Espana"));
		hotel.setRole(Role.ROLE_HOTEL);
		entityManager.persistAndFlush(hotel);

		room = new Room();
		room.setRoomNumber(101);
		room.setHotel(hotel);
		entityManager.persistAndFlush(room);

		customer = persistCustomer("reservation-dao-customer@staywell.com");
	}

	private Customer persistCustomer(String email) {
		Customer customer = new Customer();
		customer.setName("Cliente");
		customer.setEmail(email);
		customer.setPassword("hash");
		customer.setRole(Role.ROLE_CUSTOMER);
		return entityManager.persistFlushFind(customer);
	}

	private Reservation persistReservation(Customer customer, LocalDate checkin, LocalDate checkout,
			ReservationStatus status) {
		Reservation reservation = new Reservation();
		reservation.setCheckinDate(checkin);
		reservation.setCheckoutDate(checkout);
		reservation.setNoOfPerson(2);
		reservation.setStatus(status);
		reservation.setRoom(room);
		reservation.setHotel(hotel);
		reservation.setCustomer(customer);
		return entityManager.persistFlushFind(reservation);
	}
}
