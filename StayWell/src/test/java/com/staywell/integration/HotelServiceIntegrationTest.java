package com.staywell.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.dto.request.HotelRequest;
import com.staywell.dto.request.UpdatePasswordRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.HotelResponse;
import com.staywell.enums.HotelType;
import com.staywell.enums.Role;
import com.staywell.exception.HotelException;
import com.staywell.model.Address;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.repository.HotelDao;
import com.staywell.service.HotelService;
import com.staywell.service.impl.HotelServiceImpl;
import com.staywell.support.SecurityTestUtils;

/**
 * Pruebas de integración de {@link HotelServiceImpl} con los repositorios JPA reales sobre H2.
 *
 * <p>Comprueban la cooperación servicio -> DAO -> base de datos que los tests de unidad sustituyen
 * con mocks: las consultas JPQL propias ({@code getHotelByNameAndCity}, {@code getHotelByCity}),
 * las actualizaciones {@code @Modifying} y la codificación real con BCrypt.
 *
 * <p>Escenarios (partición): registro {nuevo, email de cliente existente, mismo nombre en la misma
 * ciudad, mismo nombre en otra ciudad}; actualización {nombre, tipo, contraseña} persistida;
 * consulta por ciudad {ciudad con varios hoteles, ciudad sin hoteles, otra ciudad excluida};
 * hoteles cercanos según la ciudad del cliente autenticado.
 */
@DataJpaTest
@ActiveProfiles("test")
@Import({ HotelServiceImpl.class, HotelServiceIntegrationTest.EncoderConfig.class })
class HotelServiceIntegrationTest {

	@TestConfiguration
	static class EncoderConfig {
		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder(4);
		}
	}

	private static final String PASSWORD = "Secret1@";

	@Autowired
	HotelService service;
	@Autowired
	HotelDao hotelDao;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	TestEntityManager em;

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	private static Address address(String city) {
		return new Address("Rua Real 1", city, "Galicia", "15001", "Spain");
	}

	private static HotelRequest request(String name, String email, String city) {
		return new HotelRequest(name, email, "600000000", "981000000", PASSWORD.toCharArray(), address(city),
				HotelType.HOTEL, List.of("wifi"));
	}

	private Hotel persistHotel(String name, String email, String city) {
		Hotel hotel = Hotel.builder().name(name).hotelEmail(email).password(passwordEncoder.encode(PASSWORD))
				.hotelPhone("600000000").hotelTelephone("981000000").hotelType(HotelType.HOTEL)
				.address(address(city)).role(Role.ROLE_HOTEL).build();
		em.persist(hotel);
		em.flush();
		em.clear();
		return hotel;
	}

	private Hotel reload(Hotel hotel) {
		em.flush();
		em.clear();
		return em.find(Hotel.class, hotel.getHotelId());
	}


	@Test
	void registerHotel_datosValidos_quedaPersistidoPorEmail() {
		service.registerHotel(request("Atlantico", "a@h.com", "Coruna"));

		assertTrue(hotelDao.findByHotelEmail("a@h.com").isPresent());
	}

	@Test
	void registerHotel_datosValidos_guardaHashBcryptQueValidaLaContrasena() {
		service.registerHotel(request("Atlantico", "a@h.com", "Coruna"));

		String stored = hotelDao.findByHotelEmail("a@h.com").orElseThrow().getPassword();
		assertTrue(passwordEncoder.matches(PASSWORD, stored));
	}

	@Test
	void registerHotel_emailDeClienteExistente_lanzaHotelException() {
		em.persist(Customer.builder().email("c@x.com").name("Ana").build());
		em.flush();

		assertThrows(HotelException.class, () -> service.registerHotel(request("Atlantico", "c@x.com", "Coruna")));
	}

	@Test
	void registerHotel_mismoNombreMismaCiudad_lanzaHotelException() {
		persistHotel("Atlantico", "a@h.com", "Coruna");

		assertThrows(HotelException.class, () -> service.registerHotel(request("Atlantico", "b@h.com", "Coruna")));
	}

	@Test
	void registerHotel_mismoNombreOtraCiudad_seRegistra() {
		persistHotel("Atlantico", "a@h.com", "Coruna");

		service.registerHotel(request("Atlantico", "b@h.com", "Vigo"));

		assertEquals(2, hotelDao.count());
	}


	@Test
	void updateName_credencialesCorrectas_persisteNuevoNombre() {
		Hotel hotel = persistHotel("Atlantico", "a@h.com", "Coruna");
		SecurityTestUtils.loginAsHotel("a@h.com");

		service.updateName(new UpdateRequest("Pacifico", PASSWORD.toCharArray()));

		assertEquals("Pacifico", reload(hotel).getName());
	}

	@Test
	void updateHotelType_credencialesCorrectas_persisteNuevoTipo() {
		Hotel hotel = persistHotel("Atlantico", "a@h.com", "Coruna");
		SecurityTestUtils.loginAsHotel("a@h.com");

		service.updateHotelType(new UpdateRequest("HOSTEL", PASSWORD.toCharArray()));

		assertEquals(HotelType.HOSTEL, reload(hotel).getHotelType());
	}

	@Test
	void updatePassword_nuevaValida_permiteValidarConLaNuevaContrasena() {
		Hotel hotel = persistHotel("Atlantico", "a@h.com", "Coruna");
		SecurityTestUtils.loginAsHotel("a@h.com");

		service.updatePassword(new UpdatePasswordRequest("Nuevo#2024".toCharArray(), PASSWORD.toCharArray()));

		assertTrue(passwordEncoder.matches("Nuevo#2024", reload(hotel).getPassword()));
	}

	@Test
	void updatePhone_credencialesIncorrectas_noModificaLaBaseDeDatos() {
		Hotel hotel = persistHotel("Atlantico", "a@h.com", "Coruna");
		SecurityTestUtils.loginAsHotel("a@h.com");

		try {
			service.updatePhone(new UpdateRequest("699999999", "Wrong1@x".toCharArray()));
		} catch (HotelException expected) {
			// se ignora
		}

		assertEquals("600000000", reload(hotel).getHotelPhone());
	}


	@Test
	void getHotelsInCity_variosHotelesEnVariasCiudades_devuelveSoloLosDeLaCiudad() {
		persistHotel("A", "a@h.com", "Coruna");
		persistHotel("B", "b@h.com", "Vigo");
		persistHotel("C", "c@h.com", "Coruna");

		List<String> names = service.getHotelsInCity("Coruna").stream().map(HotelResponse::getName).sorted()
				.toList();

		assertEquals(List.of("A", "C"), names);
	}

	@Test
	void getHotelsInCity_ciudadSinHoteles_lanzaHotelException() {
		persistHotel("A", "a@h.com", "Coruna");

		assertThrows(HotelException.class, () -> service.getHotelsInCity("Lugo"));
	}

	@Test
	void getHotelsNearMe_clienteDeVigo_devuelveLosHotelesDeVigo() {
		persistHotel("A", "a@h.com", "Coruna");
		persistHotel("B", "b@h.com", "Vigo");
		em.persist(Customer.builder().email("c@x.com").name("Ana").address(address("Vigo")).build());
		em.flush();
		SecurityTestUtils.loginAsCustomer("c@x.com");

		List<String> names = service.getHotelsNearMe().stream().map(HotelResponse::getName).toList();

		assertEquals(List.of("B"), names);
	}

	@Test
	void getHotelById_hotelPersistido_devuelveSuNombre() {
		Hotel hotel = persistHotel("Atlantico", "a@h.com", "Coruna");

		assertEquals("Atlantico", service.getHotelById(hotel.getHotelId()).getName());
	}
}
