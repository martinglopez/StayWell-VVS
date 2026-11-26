package com.staywell.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.staywell.config.AppConfig;
import com.staywell.enums.ReservationStatus;
import com.staywell.enums.Role;
import com.staywell.model.Admin;
import com.staywell.model.Customer;
import com.staywell.model.Hotel;
import com.staywell.model.Reservation;
import com.staywell.repository.AdminDao;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;

/**
 * Tests de {@link LoginController} con {@code @WebMvcTest} + MockMvc y la seguridad real de
 * {@link AppConfig}. El controlador usa directamente los DAO (BUG-01), así que son ellos los
 * {@code @MockBean}. La autenticación HTTP Basic real necesita {@code CustomDetailsService},
 * que no se carga en un {@code @WebMvcTest}: el usuario autenticado se simula con
 * {@code @WithMockUser}. Técnica: dinámica, funcional, caja negra.
 *
 * <p>Los filtros JWT deciden si actúan según {@code request.getServletPath()}, que MockMvc deja
 * vacío por defecto; {@link #login(String)} lo fija como lo haría el contenedor real.
 *
 * <p>Particiones: usuario autenticado que existe en BD | que no existe | sin credenciales |
 * credenciales Basic incorrectas; contenido de la respuesta (JWT en cabecera, datos sensibles,
 * cliente con reservas).
 */
@WebMvcTest(LoginController.class)
@Import(AppConfig.class)
class LoginControllerTest {

	private static final String EMAIL = "ana@staywell.com";

	@Autowired
	private MockMvc mvc;

	@MockBean
	private AdminDao adminDao;
	@MockBean
	private CustomerDao customerDao;
	@MockBean
	private HotelDao hotelDao;

	private static MockHttpServletRequestBuilder login(String path) {
		return post(path).servletPath(path);
	}

	private static Customer customer() {
		return Customer.builder().customerId(1L).name("Ana").email(EMAIL).password("$2a$10$hash")
				.dob(LocalDate.of(2000, 1, 1)).role(Role.ROLE_CUSTOMER).reservations(new ArrayList<>()).build();
	}

	private static Hotel hotel() {
		return Hotel.builder().hotelId(1L).name("Hotel Riazor").hotelEmail(EMAIL).password("$2a$10$hash")
				.role(Role.ROLE_HOTEL).rooms(new ArrayList<>()).reservations(new ArrayList<>())
				.feedbacks(new ArrayList<>()).amenities(new ArrayList<>()).build();
	}

	private static Admin admin() {
		return new Admin(1, "Root", EMAIL, "6000000000", "$2a$10$hash", Role.ROLE_ADMIN);
	}

	// ------------------------------------------------------- /customers/login

	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioExistente_devuelve202() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer()));

		mvc.perform(login("/staywell/customers/login")).andExpect(status().isAccepted());
	}

	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioExistente_devuelveElJwtEnLaCabeceraAuthorization() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer()));

		mvc.perform(login("/staywell/customers/login")).andExpect(header().exists("Authorization"));
	}

	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioExistente_devuelveSusDatos() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer()));

		mvc.perform(login("/staywell/customers/login")).andExpect(jsonPath("$.email").value(EMAIL));
	}

	// Credenciales Basic que no corresponden a ningún usuario: las rechaza el filtro de Spring Security.
	@Test
	void customerLogin_credencialesBasicIncorrectas_devuelve401() throws Exception {
		mvc.perform(login("/staywell/customers/login").with(httpBasic(EMAIL, "mala")))
				.andExpect(status().isUnauthorized());
	}

	// BUG-17: el login devuelve la entidad Customer tal cual, incluido el hash de la contraseña
	// (Customer.password no lleva @JsonProperty(access = WRITE_ONLY), a diferencia de Admin).
	@Tag("bug")
	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioExistente_noDevuelveLaContrasena() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(customer()));

		mvc.perform(login("/staywell/customers/login")).andExpect(jsonPath("$.password").doesNotExist());
	}

	// BUG-18: Customer.reservations -> Reservation.customer -> Customer... es una relación
	// bidireccional sin @JsonIgnore/@JsonManagedReference. Con una sola reserva, Jackson entra en
	// recursión infinita y lanza HttpMessageNotWritableException; como la respuesta ya está
	// comprometida, el cliente recibe un 202 con un JSON truncado e inválido.
	@Tag("bug")
	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_clienteConReservas_serializaLaRespuestaSinErrores() throws Exception {
		Customer c = customer();
		c.getReservations().add(Reservation.builder().reservationId(5L).checkinDate(LocalDate.now().plusDays(1))
				.checkoutDate(LocalDate.now().plusDays(3)).status(ReservationStatus.BOOKED).customer(c).build());
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.of(c));

		mvc.perform(login("/staywell/customers/login"))
				.andExpect(result -> assertThat(result.getResolvedException()).isNull());
	}

	// BUG-19: el usuario autenticado no está en BD; el controlador lanza BadCredentialsException,
	// pero GlobalExceptionHandler la captura como Exception genérica y responde 400 en vez de 401.
	@Tag("bug")
	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioInexistente_devuelve401() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());

		mvc.perform(login("/staywell/customers/login")).andExpect(status().isUnauthorized());
	}

	// BUG-19: sin credenciales, el endpoint es permitAll(), Authentication llega a null y
	// auth.getName() lanza NullPointerException, que acaba en un 400 en vez de 401.
	@Tag("bug")
	@Test
	void customerLogin_sinCredenciales_devuelve401() throws Exception {
		mvc.perform(login("/staywell/customers/login")).andExpect(status().isUnauthorized());
	}

	// Derivado de PiTest (NO_COVERAGE en las lambdas de orElseThrow): el mensaje de la
	// BadCredentialsException llega al cliente. El código 400 es BUG-19; aquí solo se mira el mensaje.
	@Test
	@WithMockUser(username = EMAIL, roles = "CUSTOMER")
	void customerLogin_usuarioInexistente_devuelveMensajeDeCredencialesInvalidas() throws Exception {
		when(customerDao.findByEmail(EMAIL)).thenReturn(Optional.empty());

		mvc.perform(login("/staywell/customers/login"))
				.andExpect(jsonPath("$.message").value("Invalid Username or password"));
	}

	@Test
	@WithMockUser(username = EMAIL, roles = "HOTEL")
	void hotelLogin_hotelInexistente_devuelveMensajeDeCredencialesInvalidas() throws Exception {
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.empty());

		mvc.perform(login("/staywell/hotels/login"))
				.andExpect(jsonPath("$.message").value("Invalid Username or password"));
	}

	@Test
	@WithMockUser(username = EMAIL, roles = "ADMIN")
	void adminLogin_adminInexistente_devuelveMensajeDeCredencialesInvalidas() throws Exception {
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());

		mvc.perform(login("/staywell/admins/login"))
				.andExpect(jsonPath("$.message").value("Invalid Username or password"));
	}

	// ---------------------------------------------------------- /hotels/login

	@Test
	@WithMockUser(username = EMAIL, roles = "HOTEL")
	void hotelLogin_hotelExistente_devuelve202() throws Exception {
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(hotel()));

		mvc.perform(login("/staywell/hotels/login")).andExpect(status().isAccepted());
	}

	// BUG-17: idem con Hotel.password.
	@Tag("bug")
	@Test
	@WithMockUser(username = EMAIL, roles = "HOTEL")
	void hotelLogin_hotelExistente_noDevuelveLaContrasena() throws Exception {
		when(hotelDao.findByHotelEmail(EMAIL)).thenReturn(Optional.of(hotel()));

		mvc.perform(login("/staywell/hotels/login")).andExpect(jsonPath("$.password").doesNotExist());
	}

	// ---------------------------------------------------------- /admins/login

	@Test
	@WithMockUser(username = EMAIL, roles = "ADMIN")
	void adminLogin_adminExistente_devuelve202() throws Exception {
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.of(admin()));

		mvc.perform(login("/staywell/admins/login")).andExpect(status().isAccepted());
	}

	// Admin.password sí es WRITE_ONLY: aquí no se filtra.
	@Test
	@WithMockUser(username = EMAIL, roles = "ADMIN")
	void adminLogin_adminExistente_noDevuelveLaContrasena() throws Exception {
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.of(admin()));

		mvc.perform(login("/staywell/admins/login")).andExpect(jsonPath("$.password").doesNotExist());
	}
}
