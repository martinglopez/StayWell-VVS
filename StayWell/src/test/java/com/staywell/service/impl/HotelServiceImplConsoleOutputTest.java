package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.model.Address;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.support.SecurityTestUtils;

/**
 * Hallazgo de CheckStyle (regla propia RegexpSinglelineJava,
 * checkstyle-staywell.xml): getHotelsNearMe deja dos
 * System.out.println(111) / System.out.println(222) de depuracion en
 * codigo de produccion. Clase de HotelServiceImpl, pero el hallazgo sale
 * de la herramienta de analisis estatico de Luis.
 */
class HotelServiceImplConsoleOutputTest {

	private static final String EMAIL = "cliente@staywell.com";

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	@Test
	@Tag("bug")
	// BUG-39: getHotelsNearMe
	// no deberia escribir nada en la salida estandar; son trazas de depuracion
	// olvidadas (System.out.println(111) y System.out.println(222)).
	void getHotelsNearMe_ejecucionCorrecta_noEscribeNadaEnLaSalidaEstandar() {
		CustomerDao customerDao = mock(CustomerDao.class);
		HotelDao hotelDao = mock(HotelDao.class);
		PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
		HotelServiceImpl service = new HotelServiceImpl(hotelDao, customerDao, passwordEncoder);

		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer customer = new Customer();
		customer.setAddress(new Address("Calle Falsa 123", "Coruna", "Galicia", "15001", "Espana"));
		when(customerDao.findByEmail(EMAIL)).thenReturn(java.util.Optional.of(customer));
		when(hotelDao.getHotelByCity("Coruna")).thenReturn(List.of(new Hotel()));

		PrintStream originalOut = System.out;
		ByteArrayOutputStream capturado = new ByteArrayOutputStream();
		System.setOut(new PrintStream(capturado));
		try {
			service.getHotelsNearMe();
		} finally {
			System.setOut(originalOut);
		}

		assertTrue(capturado.toString().isBlank());
	}
}
