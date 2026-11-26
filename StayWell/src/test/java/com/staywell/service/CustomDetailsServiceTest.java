package com.staywell.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.staywell.enums.Role;
import com.staywell.model.Admin;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.repository.AdminDao;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;

/**
 * loadUserByUsername: 4 particiones por el email buscado -- solo existe como
 * Customer | solo como Admin | solo como Hotel | no existe en ninguna tabla
 * (invalida). El orden de comprobacion en el servicio es Customer, Admin,
 * Hotel: se simula cada caso dejando vacios los Optional anteriores en la
 * cadena para forzar realmente esa rama.
 */
@ExtendWith(MockitoExtension.class)
class CustomDetailsServiceTest {

	@Mock
	private CustomerDao customerDao;
	@Mock
	private AdminDao adminDao;
	@Mock
	private HotelDao hotelDao;

	private CustomDetailsService service;

	private static final String EMAIL = "user@staywell.com";

	private void initService() {
		service = new CustomDetailsService();
		org.springframework.test.util.ReflectionTestUtils.setField(service, "cDao", customerDao);
		org.springframework.test.util.ReflectionTestUtils.setField(service, "aDao", adminDao);
		org.springframework.test.util.ReflectionTestUtils.setField(service, "hDao", hotelDao);
	}

	@Test
	void loadUserByUsername_soloClienteExiste_devuelveUserDetailsConElEmailDelCliente() {
		initService();
		Customer customer = new Customer();
		customer.setEmail(EMAIL);
		customer.setPassword("hash");
		customer.setRole(Role.ROLE_CUSTOMER);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());

		UserDetails result = service.loadUserByUsername(EMAIL);

		assertEquals(EMAIL, result.getUsername());
	}

	@Test
	void loadUserByUsername_soloClienteExiste_asignaAutoridadDelRolDelCliente() {
		initService();
		Customer customer = new Customer();
		customer.setEmail(EMAIL);
		customer.setPassword("hash");
		customer.setRole(Role.ROLE_CUSTOMER);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer));
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());

		UserDetails result = service.loadUserByUsername(EMAIL);

		assertTrue(result.getAuthorities().stream()
				.anyMatch(a -> a.getAuthority().equals(Role.ROLE_CUSTOMER.toString())));
	}

	@Test
	void loadUserByUsername_soloAdminExiste_devuelveUserDetailsConElEmailDelAdmin() {
		initService();
		Admin admin = new Admin();
		admin.setEmail(EMAIL);
		admin.setPassword("hash");
		admin.setRole(Role.ROLE_ADMIN);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.of(admin));
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());

		UserDetails result = service.loadUserByUsername(EMAIL);

		assertEquals(EMAIL, result.getUsername());
	}

	@Test
	void loadUserByUsername_soloHotelExiste_devuelveUserDetailsConElEmailDelHotel() {
		initService();
		Hotel hotel = new Hotel();
		hotel.setHotelEmail(EMAIL);
		hotel.setPassword("hash");
		hotel.setRole(Role.ROLE_HOTEL);
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(hotel));

		UserDetails result = service.loadUserByUsername(EMAIL);

		assertEquals(EMAIL, result.getUsername());
	}

	@Test
	void loadUserByUsername_ningunoExiste_lanzaUsernameNotFoundException() {
		initService();
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());

		assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername(EMAIL));
	}
}
