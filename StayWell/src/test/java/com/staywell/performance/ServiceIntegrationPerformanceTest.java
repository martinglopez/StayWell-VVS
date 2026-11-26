package com.staywell.performance;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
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
import com.staywell.enums.HotelType;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.Role;
import com.staywell.enums.RoomType;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.model.Room;
import com.staywell.repository.RoomDao;
import com.staywell.service.HotelService;
import com.staywell.service.RoomService;
import com.staywell.service.impl.HotelServiceImpl;
import com.staywell.service.impl.RoomServiceImpl;
import com.staywell.support.SecurityTestUtils;

import etm.core.aggregation.Aggregate;

/**
 * Rendimiento a nivel de integración (JETM + JPA + H2) con 10, 100 y 1000 elementos.
 * Se limpia el contexto de persistencia antes de cada medida para leer de la BD.
 */
@Tag("performance")
@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@Import({ RoomServiceImpl.class, HotelServiceImpl.class, ServiceIntegrationPerformanceTest.EncoderConfig.class })
class ServiceIntegrationPerformanceTest {

	@TestConfiguration
	static class EncoderConfig {
		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder(4);
		}
	}

	private static final String EMAIL = "hotel@staywell.com";
	private static final String PASSWORD = "Secret1@";
	private static final LocalDate BASE = LocalDate.now().plusDays(10);
	private static final int WARMUP = 5;
	private static final int ITERATIONS = 30;

	@Autowired
	RoomService roomService;
	@Autowired
	HotelService hotelService;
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

	@AfterAll
	static void report() {
		JetmSupport.writeReport("ServiceIntegrationPerformanceTest");
	}

	private Hotel persistHotel(String email, String name, String city) {
		Hotel hotel = Hotel.builder().name(name).hotelEmail(email).password(passwordEncoder.encode(PASSWORD))
				.hotelType(HotelType.HOTEL).role(Role.ROLE_HOTEL)
				.address(new Address("Rua Real 1", city, "Galicia", "15001", "Spain")).build();
		return em.persist(hotel);
	}

	private Hotel persistHotelWithRooms(int n) {
		Hotel hotel = persistHotel(EMAIL, "Atlantico", "Coruna");
		for (int i = 0; i < n; i++) {
			Room room = em.persist(Room.builder().roomNumber(i + 1).roomType(RoomType.AC).noOfPerson(2)
					.price(BigDecimal.valueOf(120)).available(true).hotel(hotel).build());
			LocalDate in = BASE.plusDays(100 + i % 30);
			em.persist(Reservation.builder().hotel(hotel).room(room).checkinDate(in).checkoutDate(in.plusDays(2))
					.noOfPerson(2).status(ReservationStatus.BOOKED).build());
		}
		em.flush();
		em.clear();
		return hotel;
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void getAllAvailableRoomsByHotelId_nHabitacionesYReservas_tiempoMedioDentroDelRequisito(int n) {
		Long hotelId = persistHotelWithRooms(n).getHotelId();
		DateRequest dates = new DateRequest(BASE, BASE.plusDays(2));

		Aggregate result = JetmSupport.measure("integration.RoomService.getAllAvailableRoomsByHotelId[n=" + n + "]",
				WARMUP, ITERATIONS, () -> {
					em.clear();
					return () -> roomService.getAllAvailableRoomsByHotelId(hotelId, dates);
				});

		assertTrue(result.getAverage() < PerformanceRequirements.INTEGRATION_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void addRoom_hotelConNHabitaciones_tiempoMedioDentroDelRequisito(int n) {
		persistHotelWithRooms(n);
		SecurityTestUtils.loginAsHotel(EMAIL);
		RoomRequest request = new RoomRequest(PASSWORD.toCharArray(), n + 1, RoomType.AC, 2, BigDecimal.valueOf(150),
				true);
		Long[] lastAdded = new Long[1];

		Aggregate result = JetmSupport.measure("integration.RoomService.addRoom[n=" + n + "]", WARMUP, ITERATIONS,
				() -> {
					if (lastAdded[0] != null) {
						roomDao.deleteById(lastAdded[0]);
						em.flush();
					}
					em.clear();
					return () -> {
						lastAdded[0] = roomService.addRoom(request).getRoomId();
						em.flush();
					};
				});

		assertTrue(result.getAverage() < PerformanceRequirements.INTEGRATION_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void getHotelsInCity_nHoteles_tiempoMedioDentroDelRequisito(int n) {
		for (int i = 0; i < n; i++) {
			persistHotel("h" + i + "@staywell.com", "Hotel " + i, "Coruna");
		}
		em.flush();
		em.clear();

		Aggregate result = JetmSupport.measure("integration.HotelService.getHotelsInCity[n=" + n + "]", WARMUP,
				ITERATIONS, () -> {
					em.clear();
					return () -> hotelService.getHotelsInCity("Coruna");
				});

		assertTrue(result.getAverage() < PerformanceRequirements.INTEGRATION_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}


	private Statistics statistics() {
		Statistics statistics = em.getEntityManager().getEntityManagerFactory().unwrap(SessionFactory.class)
				.getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		return statistics;
	}

	// BUG-36: relaciones EAGER -> 1 + 5*N consultas (problema N+1).
	@Tag("bug")
	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100 })
	void getHotelsInCity_nHoteles_numeroDeSentenciasSqlAcotado(int n) {
		for (int i = 0; i < n; i++) {
			persistHotel("h" + i + "@staywell.com", "Hotel " + i, "Coruna");
		}
		em.flush();
		em.clear();
		Statistics statistics = statistics();

		hotelService.getHotelsInCity("Coruna");

		assertTrue(statistics.getPrepareStatementCount() <= PerformanceRequirements.MAX_SQL_STATEMENTS,
				() -> statistics.getPrepareStatementCount() + " sentencias SQL para " + n + " hoteles");
	}

	// BUG-36
	@Tag("bug")
	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100 })
	void getAllAvailableRoomsByHotelId_nHabitaciones_numeroDeSentenciasSqlAcotado(int n) {
		Long hotelId = persistHotelWithRooms(n).getHotelId();
		Statistics statistics = statistics();

		roomService.getAllAvailableRoomsByHotelId(hotelId, new DateRequest(BASE, BASE.plusDays(2)));

		assertTrue(statistics.getPrepareStatementCount() <= PerformanceRequirements.MAX_SQL_STATEMENTS,
				() -> statistics.getPrepareStatementCount() + " sentencias SQL para " + n + " habitaciones");
	}
}
