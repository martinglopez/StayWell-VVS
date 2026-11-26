package com.staywell.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.enums.HotelType;
import com.staywell.enums.Role;
import com.staywell.enums.RoomType;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.model.Room;

/** Cada set* es una particion unica (solo camino valido: actualiza el campo). */
@DataJpaTest
@ActiveProfiles("test")
class RoomDaoTest {

	@Autowired
	private RoomDao roomDao;
	@Autowired
	private TestEntityManager entityManager;

	@Test
	void setRoomType_actualizaElTipoDeHabitacion() {
		Room room = persistRoom();

		roomDao.setRoomType(room.getRoomId(), RoomType.NON_AC);
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Room.class, room.getRoomId()).getRoomType()).isEqualTo(RoomType.NON_AC);
	}

	@Test
	void setNoOfPerson_actualizaElAforo() {
		Room room = persistRoom();

		roomDao.setNoOfPerson(room.getRoomId(), 4);
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Room.class, room.getRoomId()).getNoOfPerson()).isEqualTo(4);
	}

	@Test
	void setPrice_actualizaElPrecio() {
		Room room = persistRoom();

		roomDao.setPrice(room.getRoomId(), new BigDecimal("99.50"));
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Room.class, room.getRoomId()).getPrice()).isEqualByComparingTo("99.50");
	}

	@Test
	void setAvailable_actualizaLaDisponibilidad() {
		Room room = persistRoom();

		roomDao.setAvailable(room.getRoomId(), false);
		entityManager.flush();
		entityManager.clear();

		assertThat(entityManager.find(Room.class, room.getRoomId()).getAvailable()).isFalse();
	}

	private Room persistRoom() {
		Hotel hotel = new Hotel();
		hotel.setName("Hotel");
		hotel.setHotelEmail("room-dao@staywell.com");
		hotel.setPassword("hash");
		hotel.setHotelType(HotelType.HOTEL);
		hotel.setAddress(new Address("Calle Falsa 123", "Coruna", "Galicia", "15001", "Espana"));
		hotel.setRole(Role.ROLE_HOTEL);
		entityManager.persistAndFlush(hotel);

		Room room = new Room();
		room.setRoomNumber(101);
		room.setRoomType(RoomType.AC);
		room.setNoOfPerson(2);
		room.setPrice(new BigDecimal("50.00"));
		room.setAvailable(true);
		room.setHotel(hotel);
		return entityManager.persistFlushFind(room);
	}
}
