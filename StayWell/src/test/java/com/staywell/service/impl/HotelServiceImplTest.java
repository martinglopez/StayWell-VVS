package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.HotelRequest;
import com.staywell.dto.request.UpdatePasswordRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.HotelResponse;
import com.staywell.enums.HotelType;
import com.staywell.enums.Role;
import com.staywell.exception.CustomerException;
import com.staywell.exception.HotelException;
import com.staywell.model.Address;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.support.SecurityTestUtils;

/**
 * Pruebas de unidad de {@link HotelServiceImpl} (caja negra, con mocks de los DAO y del PasswordEncoder).
 *
 * <p>Clases de equivalencia y valores frontera por método:
 * <ul>
 * <li><b>registerHotel</b>: email {nuevo (V), ya usado por un cliente (I), ya usado por un hotel (I)};
 * nombre {libre en la ciudad (V), ya existe en la ciudad (I)}; contraseña {cumple la política (V),
 * débil (I, BUG-25)}; dirección {presente (V), nula (I, BUG-26)}.</li>
 * <li><b>update{Name,Phone,Telephone,HotelType}</b>: credenciales {correctas (V), incorrectas (I)};
 * hotel autenticado {existe (V), no existe (I, BUG-22)}; para HotelType el campo {primer valor del
 * enum HOTEL, último TINY_HOUSE (V, frontera); valor inexistente, minúsculas, cadena vacía (I, BUG-24)}.</li>
 * <li><b>updatePassword</b>: contraseña actual {correcta (V), incorrecta (I)}; nueva contraseña
 * {8 caracteres válida (V, frontera), 7 caracteres (I, frontera), sin mayúscula, sin minúscula,
 * sin dígito, sin símbolo, con espacio (I)}.</li>
 * <li><b>getHotelById</b>: id {existe (V), no existe (I)}.</li>
 * <li><b>getHotelsNearMe</b>: hoteles en la ciudad del cliente {0 (I), 1 (V, frontera), varios (V)};
 * cliente autenticado {existe (V), no existe (I, BUG-23)}.</li>
 * <li><b>getHotelsInCity</b>: hoteles en la ciudad {0 (I), 1 (V, frontera), varios (V)}.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class HotelServiceImplTest {

	private static final String HOTEL_EMAIL = "hotel@staywell.com";
	private static final String CUSTOMER_EMAIL = "cliente@staywell.com";
	private static final String RAW_PASSWORD = "Secret1@";
	private static final String ENCODED_PASSWORD = "{bcrypt}encoded";
	private static final String WRONG_PASSWORD = "Wrong1@x";
	private static final String CITY = "Coruna";
	private static final long HOTEL_ID = 7L;

	@Mock
	HotelDao hotelDao;
	@Mock
	CustomerDao customerDao;
	@Mock
	PasswordEncoder passwordEncoder;
	@InjectMocks
	HotelServiceImpl service;

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}


	private static Address address(String city) {
		return new Address("Rua Real 1", city, "Galicia", "15001", "Spain");
	}

	private static HotelRequest hotelRequest(String password) {
		return new HotelRequest("Hotel Atlantico", HOTEL_EMAIL, "600000000", "981000000",
				password.toCharArray(), address(CITY), HotelType.HOTEL, List.of("wifi"));
	}

	private static Hotel storedHotel(long id, String name) {
		return Hotel.builder().hotelId(id).name(name).hotelEmail(HOTEL_EMAIL).password(ENCODED_PASSWORD)
				.hotelTelephone("981000000").hotelType(HotelType.HOTEL).address(address(CITY))
				.amenities(List.of("wifi")).rooms(new ArrayList<>()).build();
	}

	private Hotel loggedHotel(boolean credentialsOk) {
		Hotel hotel = storedHotel(HOTEL_ID, "Hotel Atlantico");
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(hotel));
		when(passwordEncoder.matches(anyString(), any())).thenReturn(credentialsOk);
		return hotel;
	}

	private static UpdateRequest update(String field) {
		return new UpdateRequest(field, RAW_PASSWORD.toCharArray());
	}

	private static void ignoringException(Runnable action) {
		try {
			action.run();
		} catch (RuntimeException expected) {
			// se ignora
		}
	}


	@Test
	void registerHotel_emailYaUsadoPorCliente_lanzaHotelException() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.of(new Customer()));

		assertThrows(HotelException.class, () -> service.registerHotel(hotelRequest(RAW_PASSWORD)));
	}

	@Test
	void registerHotel_emailYaUsadoPorHotel_lanzaHotelException() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.of(new Hotel()));

		assertThrows(HotelException.class, () -> service.registerHotel(hotelRequest(RAW_PASSWORD)));
	}

	@Test
	void registerHotel_emailDuplicado_noGuardaHotel() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.of(new Customer()));

		ignoringException(() -> service.registerHotel(hotelRequest(RAW_PASSWORD)));

		verify(hotelDao, never()).save(any());
	}

	@Test
	void registerHotel_nombreYaExisteEnLaCiudad_lanzaHotelException() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity("Hotel Atlantico", CITY)).thenReturn(Optional.of(new Hotel()));

		assertThrows(HotelException.class, () -> service.registerHotel(hotelRequest(RAW_PASSWORD)));
	}

	@Test
	void registerHotel_nombreYaExisteEnLaCiudad_noGuardaHotel() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity("Hotel Atlantico", CITY)).thenReturn(Optional.of(new Hotel()));

		ignoringException(() -> service.registerHotel(hotelRequest(RAW_PASSWORD)));

		verify(hotelDao, never()).save(any());
	}

	private Hotel registerValidAndCaptureSaved() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity("Hotel Atlantico", CITY)).thenReturn(Optional.empty());
		when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(ENCODED_PASSWORD);

		service.registerHotel(hotelRequest(RAW_PASSWORD));

		ArgumentCaptor<Hotel> captor = ArgumentCaptor.forClass(Hotel.class);
		verify(hotelDao).save(captor.capture());
		return captor.getValue();
	}

	@Test
	void registerHotel_datosValidos_guardaContrasenaCodificada() {
		Hotel saved = registerValidAndCaptureSaved();

		assertEquals(ENCODED_PASSWORD, saved.getPassword());
	}

	@Test
	void registerHotel_datosValidos_asignaRolHotel() {
		Hotel saved = registerValidAndCaptureSaved();

		assertEquals(Role.ROLE_HOTEL, saved.getRole());
	}

	@Test
	void registerHotel_datosValidos_guardaEmailDelRequest() {
		Hotel saved = registerValidAndCaptureSaved();

		assertEquals(HOTEL_EMAIL, saved.getHotelEmail());
	}

	@Test
	void registerHotel_datosValidos_inicializaHabitacionesVacias() {
		Hotel saved = registerValidAndCaptureSaved();

		assertTrue(saved.getRooms().isEmpty());
	}

	@Test
	void registerHotel_datosValidos_devuelveRespuestaConLosDatosDelHotel() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity("Hotel Atlantico", CITY)).thenReturn(Optional.empty());
		HotelRequest request = hotelRequest(RAW_PASSWORD);
		HotelResponse expected = new HotelResponse(null, "Hotel Atlantico", "981000000",
				request.getAddress(), HotelType.HOTEL, List.of("wifi"));

		HotelResponse response = service.registerHotel(request);

		assertEquals(expected, response);
	}

	// BUG-25: registerHotel no valida la contraseña.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "123", "Abcde1@", "password", "Abcdefg@1 " })
	void registerHotel_contrasenaDebil_lanzaHotelException(String weakPassword) {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity("Hotel Atlantico", CITY)).thenReturn(Optional.empty());

		assertThrows(HotelException.class, () -> service.registerHotel(hotelRequest(weakPassword)));
	}

	// BUG-26: con dirección nula lanza NullPointerException.
	@Tag("bug")
	@Test
	void registerHotel_direccionNula_lanzaHotelException() {
		when(customerDao.findByEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());
		HotelRequest request = hotelRequest(RAW_PASSWORD);
		request.setAddress(null);

		assertThrows(HotelException.class, () -> service.registerHotel(request));
	}


	@Test
	void updateName_credencialesIncorrectas_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.updateName(update("Nuevo")));
	}

	@Test
	void updateName_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateName(update("Nuevo")));

		verify(hotelDao, never()).setNameOfHotel(anyLong(), anyString());
	}

	@Test
	void updateName_credencialesCorrectas_actualizaNombreDelHotelAutenticado() {
		loggedHotel(true);

		service.updateName(update("Nuevo"));

		verify(hotelDao).setNameOfHotel(HOTEL_ID, "Nuevo");
	}

	@Test
	void updateName_credencialesCorrectas_devuelveMensajeDeExito() {
		loggedHotel(true);

		assertEquals("Updated hotel name successfully", service.updateName(update("Nuevo")));
	}

	// BUG-22: Optional.get() sin comprobar -> NoSuchElementException.
	@Tag("bug")
	@Test
	void updateName_hotelAutenticadoNoExiste_lanzaHotelException() {
		SecurityTestUtils.loginAsHotel(HOTEL_EMAIL);
		when(hotelDao.findByHotelEmail(HOTEL_EMAIL)).thenReturn(Optional.empty());

		assertThrows(HotelException.class, () -> service.updateName(update("Nuevo")));
	}

	@Test
	void updatePhone_credencialesIncorrectas_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.updatePhone(update("611111111")));
	}

	@Test
	void updatePhone_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updatePhone(update("611111111")));

		verify(hotelDao, never()).setPhoneOfHotel(anyLong(), anyString());
	}

	@Test
	void updatePhone_credencialesCorrectas_actualizaTelefonoDelHotelAutenticado() {
		loggedHotel(true);

		service.updatePhone(update("611111111"));

		verify(hotelDao).setPhoneOfHotel(HOTEL_ID, "611111111");
	}

	@Test
	void updatePhone_credencialesCorrectas_devuelveMensajeDeExito() {
		loggedHotel(true);

		assertEquals("Updated hotel phone successfully", service.updatePhone(update("611111111")));
	}

	@Test
	void updateTelephone_credencialesIncorrectas_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.updateTelephone(update("981222222")));
	}

	@Test
	void updateTelephone_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateTelephone(update("981222222")));

		verify(hotelDao, never()).setTelephoneOfHotel(anyLong(), anyString());
	}

	@Test
	void updateTelephone_credencialesCorrectas_actualizaTelefonoFijoDelHotelAutenticado() {
		loggedHotel(true);

		service.updateTelephone(update("981222222"));

		verify(hotelDao).setTelephoneOfHotel(HOTEL_ID, "981222222");
	}

	@Test
	void updateTelephone_credencialesCorrectas_devuelveMensajeDeExito() {
		loggedHotel(true);

		assertEquals("Updated hotel telephone successfully", service.updateTelephone(update("981222222")));
	}


	@Test
	void updateHotelType_credencialesIncorrectas_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.updateHotelType(update("RESORT")));
	}

	@Test
	void updateHotelType_credencialesIncorrectas_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updateHotelType(update("RESORT")));

		verify(hotelDao, never()).setHotelType(anyLong(), any());
	}

	/** Valores frontera del enum (primero y último) y uno intermedio. */
	@ParameterizedTest
	@EnumSource(value = HotelType.class, names = { "HOTEL", "RESORT", "TINY_HOUSE" })
	void updateHotelType_tipoValido_actualizaTipo(HotelType type) {
		loggedHotel(true);

		service.updateHotelType(update(type.name()));

		verify(hotelDao).setHotelType(HOTEL_ID, type);
	}

	@Test
	void updateHotelType_tipoValido_devuelveMensajeDeExito() {
		loggedHotel(true);

		assertEquals("Updated hotel type successfully", service.updateHotelType(update("VILLA")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "CASTLE", "hotel", "" })
	void updateHotelType_tipoInexistente_noActualiza(String invalidType) {
		loggedHotel(true);

		ignoringException(() -> service.updateHotelType(update(invalidType)));

		verify(hotelDao, never()).setHotelType(anyLong(), any());
	}

	// BUG-24: tipo inexistente -> IllegalArgumentException.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "CASTLE", "hotel", "" })
	void updateHotelType_tipoInexistente_lanzaHotelException(String invalidType) {
		loggedHotel(true);

		assertThrows(HotelException.class, () -> service.updateHotelType(update(invalidType)));
	}


	private UpdatePasswordRequest passwordRequest(String newPassword) {
		return new UpdatePasswordRequest(newPassword.toCharArray(), RAW_PASSWORD.toCharArray());
	}

	@Test
	void updatePassword_contrasenaActualIncorrecta_lanzaHotelException() {
		loggedHotel(false);

		assertThrows(HotelException.class, () -> service.updatePassword(passwordRequest("NewPass1@")));
	}

	@Test
	void updatePassword_contrasenaActualIncorrecta_noActualiza() {
		loggedHotel(false);

		ignoringException(() -> service.updatePassword(passwordRequest("NewPass1@")));

		verify(hotelDao, never()).setHotelPassword(anyLong(), anyString());
	}

	/** Frontera inferior de longitud (8) y un valor típico. */
	@ParameterizedTest
	@ValueSource(strings = { "Abcdef1@", "MuyLarga#2024xyz" })
	void updatePassword_nuevaContrasenaValida_guardaContrasenaCodificada(String newPassword) {
		loggedHotel(true);
		when(passwordEncoder.encode(newPassword)).thenReturn("{bcrypt}new");

		service.updatePassword(passwordRequest(newPassword));

		verify(hotelDao).setHotelPassword(HOTEL_ID, "{bcrypt}new");
	}

	@Test
	void updatePassword_nuevaContrasenaValida_devuelveMensajeDeExito() {
		loggedHotel(true);

		assertEquals("Password updated successfully!", service.updatePassword(passwordRequest("Abcdef1@")));
	}

	/**
	 * Clases inválidas: 7 caracteres (frontera), sin mayúscula, sin minúscula, sin dígito,
	 * sin símbolo y con espacio.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "Abcde1@", "abcdef1@", "ABCDEF1@", "Abcdefg@", "Abcdefg1", "Abc def1@" })
	void updatePassword_nuevaContrasenaInvalida_noActualiza(String newPassword) {
		loggedHotel(true);

		ignoringException(() -> service.updatePassword(passwordRequest(newPassword)));

		verify(hotelDao, never()).setHotelPassword(anyLong(), anyString());
	}

	// BUG-21: lanza CustomerException en vez de HotelException.
	@Tag("bug")
	@ParameterizedTest
	@ValueSource(strings = { "Abcde1@", "abcdef1@", "ABCDEF1@", "Abcdefg@", "Abcdefg1", "Abc def1@" })
	void updatePassword_nuevaContrasenaInvalida_lanzaHotelException(String newPassword) {
		loggedHotel(true);

		assertThrows(HotelException.class, () -> service.updatePassword(passwordRequest(newPassword)));
	}


	@Test
	void getHotelById_idExistente_devuelveHotel() {
		when(hotelDao.findById(1L)).thenReturn(Optional.of(storedHotel(1L, "Hotel Atlantico")));

		assertEquals(1L, service.getHotelById(1L).getHotelId());
	}

	@Test
	void getHotelById_idInexistente_lanzaHotelException() {
		when(hotelDao.findById(99L)).thenReturn(Optional.empty());

		assertThrows(HotelException.class, () -> service.getHotelById(99L));
	}

	private void loggedCustomer() {
		SecurityTestUtils.loginAsCustomer(CUSTOMER_EMAIL);
		Customer customer = Customer.builder().email(CUSTOMER_EMAIL).address(address(CITY)).build();
		when(customerDao.findByEmail(CUSTOMER_EMAIL)).thenReturn(Optional.of(customer));
	}

	@Test
	void getHotelsNearMe_sinHotelesEnLaCiudad_lanzaHotelException() {
		loggedCustomer();
		when(hotelDao.getHotelByCity(CITY)).thenReturn(Collections.emptyList());

		assertThrows(HotelException.class, () -> service.getHotelsNearMe());
	}

	@Test
	void getHotelsNearMe_unHotel_devuelveListaDeUno() {
		loggedCustomer();
		when(hotelDao.getHotelByCity(CITY)).thenReturn(List.of(storedHotel(1L, "A")));

		assertEquals(1, service.getHotelsNearMe().size());
	}

	@Test
	void getHotelsNearMe_variosHoteles_devuelveTodosEnOrden() {
		loggedCustomer();
		when(hotelDao.getHotelByCity(CITY))
				.thenReturn(List.of(storedHotel(1L, "A"), storedHotel(2L, "B"), storedHotel(3L, "C")));

		assertEquals(List.of("A", "B", "C"),
				service.getHotelsNearMe().stream().map(HotelResponse::getName).toList());
	}

	@Test
	void getHotelsNearMe_clienteAutenticado_buscaEnLaCiudadDelCliente() {
		loggedCustomer();
		when(hotelDao.getHotelByCity(CITY)).thenReturn(List.of(storedHotel(1L, "A")));

		service.getHotelsNearMe();

		verify(hotelDao).getHotelByCity(CITY);
	}

	// BUG-23: Optional.get() sin comprobar -> NoSuchElementException.
	@Tag("bug")
	@Test
	void getHotelsNearMe_clienteAutenticadoNoExiste_lanzaCustomerException() {
		SecurityTestUtils.loginAsCustomer(CUSTOMER_EMAIL);
		when(customerDao.findByEmail(CUSTOMER_EMAIL)).thenReturn(Optional.empty());

		assertThrows(CustomerException.class, () -> service.getHotelsNearMe());
	}

	@Test
	void getHotelsInCity_sinHoteles_lanzaHotelException() {
		when(hotelDao.getHotelByCity("Lugo")).thenReturn(Collections.emptyList());

		assertThrows(HotelException.class, () -> service.getHotelsInCity("Lugo"));
	}

	@Test
	void getHotelsInCity_unHotel_devuelveListaDeUno() {
		when(hotelDao.getHotelByCity(CITY)).thenReturn(List.of(storedHotel(1L, "A")));

		assertEquals(1, service.getHotelsInCity(CITY).size());
	}

	@Test
	void getHotelsInCity_variosHoteles_devuelveSusIdentificadores() {
		when(hotelDao.getHotelByCity(CITY))
				.thenReturn(List.of(storedHotel(1L, "A"), storedHotel(2L, "B")));

		assertEquals(List.of(1L, 2L),
				service.getHotelsInCity(CITY).stream().map(HotelResponse::getHotelId).toList());
	}
}
