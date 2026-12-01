package com.staywell.integration;

import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.staywell.dto.request.UpdateRequest;
import com.staywell.enums.HotelType;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.Role;
import com.staywell.enums.RoomType;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.HotelDao;
import com.staywell.repository.ReservationDao;
import com.staywell.repository.RoomDao;
import com.staywell.service.RoomService;
import com.staywell.service.impl.RoomServiceImpl;
import com.staywell.support.SecurityTestUtils;

/**
 * Integración de {@link RoomServiceImpl} con los DAO reales sobre H2, sin la transacción que
 * {@code @DataJpaTest} pone a cada test: el servicio abre y cierra la suya, como en ejecución real.
 */
@DataJpaTest
@ActiveProfiles("test")
@Import({ RoomServiceImpl.class, RoomServiceTransactionIntegrationTest.EncoderConfig.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RoomServiceTransactionIntegrationTest {

	@TestConfiguration
	static class EncoderConfig {
		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder(4);
		}
	}

	private static final String EMAIL = "hotel@staywell.com";
	private static final String PASSWORD = "Secret1@";

	@Autowired
	private RoomService service;
	@Autowired
	private HotelDao hotelDao;
	@Autowired
	private RoomDao roomDao;
	@Autowired
	private ReservationDao reservationDao;
	@Autowired
	private PasswordEncoder passwordEncoder;

	// Aquí no hay rollback automático: hay que borrar los datos a mano.
	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
		reservationDao.deleteAllInBatch();
		roomDao.deleteAllInBatch();
		hotelDao.deleteAllInBatch();
	}

	private Room saveRoomWithBooking() {
		Hotel hotel = hotelDao.save(Hotel.builder().name("Atlantico").hotelEmail(EMAIL)
				.password(passwordEncoder.encode(PASSWORD)).hotelType(HotelType.HOTEL).role(Role.ROLE_HOTEL)
				.address(new Address("Rua Real 1", "Coruna", "Galicia", "15001", "Spain")).build());
		Room room = roomDao.save(Room.builder().roomNumber(10).roomType(RoomType.AC).noOfPerson(2)
				.price(BigDecimal.valueOf(120)).available(true).hotel(hotel).build());
		reservationDao.save(Reservation.builder().hotel(hotel).room(room).checkinDate(LocalDate.now().plusDays(5))
				.checkoutDate(LocalDate.now().plusDays(7)).noOfPerson(2).status(ReservationStatus.BOOKED).build());
		return room;
	}

	// BUG-47: removeRoom marca la habitación como no disponible y después lanza RoomException
	// (RuntimeException). El servicio es @Transactional, así que el cambio se deshace.
	@Tag("bug")
	@Test
	void removeRoom_conReservaPendiente_quedaNoDisponibleTrasLaTransaccion() {
		Long roomId = saveRoomWithBooking().getRoomId();
		SecurityTestUtils.loginAsHotel(EMAIL);

		catchThrowable(() -> service.removeRoom(new UpdateRequest(roomId.toString(), PASSWORD.toCharArray())));

		assertFalse(roomDao.findById(roomId).orElseThrow().getAvailable());
	}
}
