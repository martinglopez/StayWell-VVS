package com.staywell.performance;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.enums.HotelType;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.service.impl.HotelServiceImpl;

import etm.core.aggregation.Aggregate;

/**
 * Rendimiento de getHotelsInCity a nivel de unidad (JETM + mocks) con 10, 100 y 1000 hoteles.
 */
@Tag("performance")
class HotelServicePerformanceTest {

	private static final int WARMUP = 50;
	private static final int ITERATIONS = 200;

	@AfterAll
	static void report() {
		JetmSupport.writeReport("HotelServicePerformanceTest");
	}

	@ParameterizedTest(name = "n = {0}")
	@ValueSource(ints = { 10, 100, 1000 })
	void getHotelsInCity_nHoteles_tiempoMedioDentroDelRequisito(int n) {
		List<Hotel> hotels = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			hotels.add(Hotel.builder().hotelId((long) i).name("Hotel " + i).hotelTelephone("981000000")
					.hotelType(HotelType.HOTEL).address(new Address("Rua " + i, "Coruna", "Galicia", "15001", "Spain"))
					.amenities(List.of("wifi")).build());
		}
		HotelDao hotelDao = mock(HotelDao.class);
		when(hotelDao.getHotelByCity("Coruna")).thenReturn(hotels);
		HotelServiceImpl service = new HotelServiceImpl(hotelDao, mock(CustomerDao.class), mock(PasswordEncoder.class));

		Aggregate result = JetmSupport.measure("unit.HotelService.getHotelsInCity[n=" + n + "]", WARMUP, ITERATIONS,
				() -> () -> service.getHotelsInCity("Coruna"));

		assertTrue(result.getAverage() < PerformanceRequirements.UNIT_MAX_AVG_MS,
				() -> "Media " + result.getAverage() + " ms");
	}
}
