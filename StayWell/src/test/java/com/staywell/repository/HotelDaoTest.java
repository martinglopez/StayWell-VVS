package com.staywell.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.enums.HotelType;
import com.staywell.enums.Role;
import com.staywell.model.Address;
import com.staywell.model.Hotel;

/**
 * Particiones: email existente/inexistente; ciudad con hoteles/sin hoteles;
 * combinacion nombre+ciudad que existe / nombre correcto pero ciudad distinta
 * (no debe encontrarlo: comprueba que el AND realmente filtra por ambos
 * campos, no solo por uno).
 */
@DataJpaTest
@ActiveProfiles("test")
class HotelDaoTest {

	@Autowired
	private HotelDao hotelDao;
	@Autowired
	private TestEntityManager entityManager;

	@Test
	void findByHotelEmail_hotelExistente_loEncuentra() {
		Hotel hotel = persistHotel("hotel@staywell.com", "Hotel Central", "Coruna");

		Optional<Hotel> result = hotelDao.findByHotelEmail("hotel@staywell.com");

		assertThat(result).contains(hotel);
	}

	@Test
	void findByHotelEmail_hotelInexistente_devuelveOptionalVacio() {
		Optional<Hotel> result = hotelDao.findByHotelEmail("fantasma@staywell.com");

		assertThat(result).isEmpty();
	}

	@Test
	void setNameOfHotel_actualizaElNombre() {
		Hotel hotel = persistHotel("n@staywell.com", "Nombre Viejo", "Coruna");

		hotelDao.setNameOfHotel(hotel.getHotelId(), "Nombre Nuevo");
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Hotel.class, hotel.getHotelId()).getName()).isEqualTo("Nombre Nuevo");
	}

	@Test
	void setHotelPassword_actualizaLaPassword() {
		Hotel hotel = persistHotel("p@staywell.com", "Hotel", "Coruna");

		hotelDao.setHotelPassword(hotel.getHotelId(), "nuevo-hash");
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Hotel.class, hotel.getHotelId()).getPassword()).isEqualTo("nuevo-hash");
	}

	@Test
	void setPhoneOfHotel_actualizaElTelefono() {
		Hotel hotel = persistHotel("tel@staywell.com", "Hotel", "Coruna");

		hotelDao.setPhoneOfHotel(hotel.getHotelId(), "699887766");
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Hotel.class, hotel.getHotelId()).getHotelPhone()).isEqualTo("699887766");
	}

	@Test
	void setTelephoneOfHotel_actualizaElTelefonoFijo() {
		Hotel hotel = persistHotel("fijo@staywell.com", "Hotel", "Coruna");

		hotelDao.setTelephoneOfHotel(hotel.getHotelId(), "981112233");
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Hotel.class, hotel.getHotelId()).getHotelTelephone()).isEqualTo("981112233");
	}

	@Test
	void setHotelType_actualizaElTipoDeHotel() {
		Hotel hotel = persistHotel("tipo@staywell.com", "Hotel", "Coruna");

		hotelDao.setHotelType(hotel.getHotelId(), HotelType.RESORT);
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Hotel.class, hotel.getHotelId()).getHotelType()).isEqualTo(HotelType.RESORT);
	}

	@Test
	void getHotelByCity_devuelveSoloLosHotelesDeEsaCiudad() {
		persistHotel("a@staywell.com", "Hotel A", "Coruna");
		persistHotel("b@staywell.com", "Hotel B", "Vigo");

		List<Hotel> result = hotelDao.getHotelByCity("Coruna");

		assertThat(result).extracting(Hotel::getName).containsExactly("Hotel A");
	}

	@Test
	void getHotelByCity_ciudadSinHoteles_devuelveListaVacia() {
		persistHotel("a@staywell.com", "Hotel A", "Coruna");

		List<Hotel> result = hotelDao.getHotelByCity("Lugo");

		assertThat(result).isEmpty();
	}

	@Test
	void getHotelByNameAndCity_nombreYCiudadCoinciden_loEncuentra() {
		persistHotel("a@staywell.com", "Hotel Unico", "Coruna");

		Optional<Hotel> result = hotelDao.getHotelByNameAndCity("Hotel Unico", "Coruna");

		assertThat(result).isPresent();
	}

	@Test
	void getHotelByNameAndCity_nombreCoincideConCiudadDistinta_noLoEncuentra() {
		persistHotel("a@staywell.com", "Hotel Unico", "Coruna");

		Optional<Hotel> result = hotelDao.getHotelByNameAndCity("Hotel Unico", "Vigo");

		assertThat(result).isEmpty();
	}

	private Hotel persistHotel(String email, String name, String city) {
		Hotel hotel = new Hotel();
		hotel.setName(name);
		hotel.setHotelEmail(email);
		hotel.setPassword("hash");
		hotel.setHotelPhone("611223344");
		hotel.setHotelType(HotelType.HOTEL);
		hotel.setAddress(new Address("Calle Falsa 123", city, "Galicia", "15001", "Espana"));
		hotel.setRole(Role.ROLE_HOTEL);
		return entityManager.persistFlushFind(hotel);
	}
}
