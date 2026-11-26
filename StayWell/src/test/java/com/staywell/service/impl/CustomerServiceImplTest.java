package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.CustomerRequest;
import com.staywell.dto.request.UpdatePasswordRequest;
import com.staywell.dto.request.UpdateRequest;
import com.staywell.dto.response.CustomerResponse;
import com.staywell.enums.Gender;
import com.staywell.enums.Role;
import com.staywell.exception.CustomerException;
import com.staywell.model.Address;
import com.staywell.model.Customer;
import com.staywell.model.Reservation;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.DeleteReasonDao;
import com.staywell.repository.HotelDao;
import com.staywell.support.SecurityTestUtils;

/**
 * Particion de equivalencia / valores frontera por metodo (ver tambien jqwik
 * CustomerPasswordPropertyTest para la propiedad completa de la contrasena):
 *
 * registerCustomer: email ya existe como Customer | ya existe como Hotel | no existe (valido)
 * password: longitud 7 (invalida, frontera) | sin simbolo especial (invalida) | con espacio (invalida)
 * | longitud 8 cumpliendo todas las clases (valida, frontera)
 *
 * updateName / updatePhone: password de credenciales incorrecta | correcta
 *
 * updatePassword: password actual incorrecta | password actual correcta pero nueva invalida (longitud 7) |
 * ambas correctas (longitud 8, valida)
 *
 * deleteCustomer: password incorrecta | reserva con checkout = hoy (frontera, bloquea) |
 * reserva con checkout = manana (bloquea) | reserva con checkout = ayer (frontera, permite) |
 * sin reservas (permite)
 *
 * getToBeDeletedCustomers: lista vacia (invalida) | lista no vacia (valida)
 *
 * viewProfile: cliente autenticado existe en BD (valido) | cliente autenticado no existe en BD (bug)
 */
@ExtendWith(MockitoExtension.class)
class CustomerServiceImplTest {

	@Mock
	private CustomerDao customerDao;
	@Mock
	private HotelDao hotelDao;
	@Mock
	private PasswordEncoder passwordEncoder;
	@Mock
	private DeleteReasonDao deleteReasonDao;

	private CustomerServiceImpl service;

	private static final String VALID_PASSWORD = "Abcdefg1@";
	private static final String EMAIL = "cliente@staywell.com";

	CustomerServiceImplTest() {
		// @InjectMocks no soporta bien char[] ni el orden del @AllArgsConstructor
		// con 4 dependencias del mismo "tipo generico"; se instancia a mano.
	}

	private void initService() {
		service = new CustomerServiceImpl(customerDao, hotelDao, passwordEncoder, deleteReasonDao);
	}

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	// ---------- registerCustomer ----------

	@Test
	void registerCustomer_emailYaRegistradoComoCliente_lanzaCustomerException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(new Customer()));
		CustomerRequest request = buildCustomerRequest(EMAIL, VALID_PASSWORD);

		assertThrows(CustomerException.class, () -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_emailYaRegistradoComoHotel_lanzaCustomerException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(new com.staywell.model.Hotel()));
		CustomerRequest request = buildCustomerRequest(EMAIL, VALID_PASSWORD);

		assertThrows(CustomerException.class, () -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_passwordDe7Caracteres_lanzaCustomerException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		CustomerRequest request = buildCustomerRequest(EMAIL, "Abcde1@"); // 7 chars, frontera inferior

		assertThrows(CustomerException.class, () -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_passwordDe8Caracteres_seAceptaYNoLanzaExcepcion() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		CustomerRequest request = buildCustomerRequest(EMAIL, "Abcdef1@"); // 8 chars, frontera inferior exacta

		assertDoesNotThrow(() -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_passwordSinSimboloEspecial_lanzaCustomerException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		CustomerRequest request = buildCustomerRequest(EMAIL, "Abcdefgh1");

		assertThrows(CustomerException.class, () -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_passwordConEspacio_lanzaCustomerException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		CustomerRequest request = buildCustomerRequest(EMAIL, "Abcde 1@");

		assertThrows(CustomerException.class, () -> service.registerCustomer(request));
	}

	@Test
	void registerCustomer_datosValidos_guardaClienteConPasswordCodificada() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode(VALID_PASSWORD)).thenReturn("hash-encoded");
		CustomerRequest request = buildCustomerRequest(EMAIL, VALID_PASSWORD);

		service.registerCustomer(request);

		verify(customerDao).save(argThat(c -> "hash-encoded".equals(c.getPassword())));
	}

	@Test
	void registerCustomer_datosValidos_devuelveRespuestaConEmailDelCliente() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());
		CustomerRequest request = buildCustomerRequest(EMAIL, VALID_PASSWORD);

		CustomerResponse response = service.registerCustomer(request);

		assertEquals(EMAIL, response.getEmail());
	}

	// ---------- updateName ----------

	@Test
	void updateName_passwordIncorrecta_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(false);
		UpdateRequest request = new UpdateRequest("Nuevo Nombre", "mala".toCharArray());

		assertThrows(CustomerException.class, () -> service.updateName(request));
	}

	@Test
	void updateName_passwordCorrecta_actualizaNombreEnBD() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("Nuevo Nombre", VALID_PASSWORD.toCharArray());

		service.updateName(request);

		verify(customerDao).setCustomerEmail(42L, "Nuevo Nombre");
	}

	@Test
	void updateName_passwordCorrecta_devuelveMensajeDeConfirmacion() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("Nuevo Nombre", VALID_PASSWORD.toCharArray());

		String result = service.updateName(request);

		assertEquals("Name updated successfully!", result);
	}

	// ---------- updatePassword ----------

	@Test
	void updatePassword_passwordActualIncorrecta_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(false);
		UpdatePasswordRequest request = new UpdatePasswordRequest(VALID_PASSWORD.toCharArray(), "mala".toCharArray());

		assertThrows(CustomerException.class, () -> service.updatePassword(request));
	}

	@Test
	void updatePassword_nuevaPasswordNoCumpleRegex_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdatePasswordRequest request = new UpdatePasswordRequest("Abcde1@".toCharArray(), VALID_PASSWORD.toCharArray());

		assertThrows(CustomerException.class, () -> service.updatePassword(request));
	}

	@Test
	void updatePassword_credencialesYNuevaPasswordValidas_guardaPasswordCodificada() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		when(passwordEncoder.encode("Nuevapass1@")).thenReturn("nuevo-hash");
		UpdatePasswordRequest request = new UpdatePasswordRequest("Nuevapass1@".toCharArray(), VALID_PASSWORD.toCharArray());

		service.updatePassword(request);

		verify(customerDao).setCustomerPassword(42L, "nuevo-hash");
	}

	@Test
	void updatePassword_credencialesYNuevaPasswordValidas_devuelveMensajeDeConfirmacion() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		when(passwordEncoder.encode("Nuevapass1@")).thenReturn("nuevo-hash");
		UpdatePasswordRequest request = new UpdatePasswordRequest("Nuevapass1@".toCharArray(), VALID_PASSWORD.toCharArray());

		String result = service.updatePassword(request);

		assertEquals("Password updated successfully!", result);
	}

	// ---------- updatePhone ----------

	@Test
	void updatePhone_passwordIncorrecta_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(false);
		UpdateRequest request = new UpdateRequest("611223344", "mala".toCharArray());

		assertThrows(CustomerException.class, () -> service.updatePhone(request));
	}

	@Test
	void updatePhone_passwordCorrecta_actualizaTelefonoEnBD() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("611223344", VALID_PASSWORD.toCharArray());

		service.updatePhone(request);

		verify(customerDao).setCustomerPhone(42L, "611223344");
	}

	@Test
	void updatePhone_passwordCorrecta_devuelveMensajeDeConfirmacion() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setCustomerId(42L);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("611223344", VALID_PASSWORD.toCharArray());

		String result = service.updatePhone(request);

		assertEquals("Phone updated successfully!", result);
	}

	// ---------- deleteCustomer ----------

	@Test
	void deleteCustomer_passwordIncorrecta_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(new ArrayList<>());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(false);
		UpdateRequest request = new UpdateRequest("motivo", "mala".toCharArray());

		assertThrows(CustomerException.class, () -> service.deleteCustomer(request));
	}

	@Test
	void deleteCustomer_reservaConCheckoutHoy_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(List.of(reservationWithCheckout(LocalDate.now())));
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		assertThrows(CustomerException.class, () -> service.deleteCustomer(request));
	}

	@Test
	void deleteCustomer_reservaConCheckoutManana_lanzaCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(List.of(reservationWithCheckout(LocalDate.now().plusDays(1))));
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		assertThrows(CustomerException.class, () -> service.deleteCustomer(request));
	}

	@Test
	void deleteCustomer_reservaConCheckoutAyer_marcaCuentaParaBorrado() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(List.of(reservationWithCheckout(LocalDate.now().minusDays(1))));
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		service.deleteCustomer(request);

		assertEquals(true, current.isToBeDeleted());
	}

	@Test
	void deleteCustomer_cuentaValidaParaBorrado_registraLaFechaProgramadaDeBorrado() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(new ArrayList<>());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		service.deleteCustomer(request);

		assertEquals(true, current.getDeletionScheduledAt() != null);
	}

	@Test
	void deleteCustomer_eliminacionCorrecta_devuelveMensajeDeConfirmacion() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(new ArrayList<>());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		String result = service.deleteCustomer(request);

		assertEquals("Account schelduled for deletion. To recovered loggin again within 24 hours", result);
	}

	@Test
	void deleteCustomer_sinReservas_marcaCuentaParaBorrado() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(new ArrayList<>());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("motivo", VALID_PASSWORD.toCharArray());

		service.deleteCustomer(request);

		assertEquals(true, current.isToBeDeleted());
	}

	@Test
	void deleteCustomer_eliminacionCorrecta_persisteElMotivoDeBorrado() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		Customer current = buildCustomer(EMAIL, "hash");
		current.setReservations(new ArrayList<>());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(current));
		when(passwordEncoder.matches(anyString(), eq("hash"))).thenReturn(true);
		UpdateRequest request = new UpdateRequest("ya no lo uso", VALID_PASSWORD.toCharArray());

		service.deleteCustomer(request);

		verify(deleteReasonDao).save(argThat(reason -> "ya no lo uso".equals(reason.getReason())));
	}

	// ---------- getToBeDeletedCustomers ----------

	@Test
	void getToBeDeletedCustomers_sinClientesPendientes_lanzaCustomerException() {
		initService();
		when(customerDao.findByToBeDeleted(true)).thenReturn(new ArrayList<>());

		assertThrows(CustomerException.class, () -> service.getToBeDeletedCustomers());
	}

	@Test
	void getToBeDeletedCustomers_conClientesPendientes_devuelveListaConElMismoTamano() {
		initService();
		when(customerDao.findByToBeDeleted(true)).thenReturn(List.of(buildCustomer(EMAIL, "hash")));

		List<CustomerResponse> result = service.getToBeDeletedCustomers();

		assertEquals(1, result.size());
	}

	// ---------- viewProfile ----------

	@Test
	void viewProfile_clienteAutenticadoExiste_devuelvePerfilConEmailCorrecto() {
		initService();
		SecurityTestUtils.loginAsCustomer(EMAIL);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(buildCustomer(EMAIL, "hash")));

		CustomerResponse response = service.viewProfile();

		assertEquals(EMAIL, response.getEmail());
	}

	@Test
	@Tag("bug")
	// BUG-02: getCurrentLoggedInCustomer() hace Optional.get() sin comprobar presencia.
	// Si el usuario autenticado no tiene Customer asociado en BD, el servicio deberia
	// lanzar una CustomerException (excepcion de dominio) y no una NoSuchElementException.
	void viewProfile_clienteAutenticadoNoExisteEnBD_deberiaLanzarCustomerException() {
		initService();
		SecurityTestUtils.loginAsCustomer("fantasma@staywell.com");
		when(customerDao.findByEmail("fantasma@staywell.com")).thenReturn(Optional.empty());

		assertThrows(CustomerException.class, () -> service.viewProfile());
	}

	// ---------- helpers ----------

	private static CustomerRequest buildCustomerRequest(String email, String password) {
		return new CustomerRequest("Nombre Apellido", email, password.toCharArray(), "611223344", Gender.MALE,
				LocalDate.of(1995, 5, 20), new Address("Calle Falsa 123", "Coruna", "Galicia", "15001", "Espana"));
	}

	private static Customer buildCustomer(String email, String encodedPassword) {
		Customer customer = new Customer();
		customer.setEmail(email);
		customer.setPassword(encodedPassword);
		customer.setRole(Role.ROLE_CUSTOMER);
		customer.setReservations(new ArrayList<>());
		return customer;
	}

	private static Reservation reservationWithCheckout(LocalDate checkoutDate) {
		Reservation reservation = new Reservation();
		reservation.setCheckoutDate(checkoutDate);
		return reservation;
	}

	// Mockito argThat no esta importado estaticamente para no chocar con eq(); se referencia completo.
	private static <T> T argThat(org.mockito.ArgumentMatcher<T> matcher) {
		return org.mockito.Mockito.argThat(matcher);
	}
}
