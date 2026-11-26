package com.staywell.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Date;
import java.util.List;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import com.staywell.support.SecurityTestUtils;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * Tests de unidad de los filtros JWT ({@link JwtTokenValidatorFilter} y {@link JwtTokenGeneratorFilter}).
 * Se llama directamente a doFilter con peticiones de spring-test, sin levantar Spring.
 *
 * <p>Particiones del validador:
 * <ul>
 * <li>Cabecera Authorization: ausente | "Bearer " + token válido | token firmado con otra clave |
 *     token caducado | token mal formado | más corta que el prefijo ("Bearer", 6 caracteres, límite).</li>
 * <li>Ruta: de login (el validador no actúa) | cualquier otra.</li>
 * <li>Formato: token tal como lo emite el login (sin "Bearer ") | prefijo distinto de "Bearer" |
 *     credenciales Basic (BUG-38).</li>
 * </ul>
 * Generador: ruta de login con usuario autenticado | sin autenticar | ruta que no es de login.
 */
class JwtFiltersTest {

	private static final String EMAIL = "cliente@staywell.com";
	private static final String LOGIN = "/staywell/customers/login";
	private static final String OTRA_RUTA = "/staywell/reservations/get/by-customer";

	private final JwtTokenValidatorFilter validator = new JwtTokenValidatorFilter();
	private final JwtTokenGeneratorFilter generator = new JwtTokenGeneratorFilter();

	@AfterEach
	void tearDown() {
		SecurityTestUtils.logout();
	}

	private static SecretKey clave(String secreto) {
		return Keys.hmacShaKeyFor(secreto.getBytes());
	}

	private static String token(SecretKey key, Date caducidad) {
		return Jwts.builder().claim("username", EMAIL).claim("authorities", "ROLE_CUSTOMER")
				.setIssuedAt(new Date()).setExpiration(caducidad).signWith(key).compact();
	}

	private static String tokenValido() {
		return token(clave(SecurityConstants.JWT_KEY), new Date(System.currentTimeMillis() + 60_000));
	}

	private static MockHttpServletRequest peticion(String ruta, String authorization) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", ruta);
		request.setServletPath(ruta);
		if (authorization != null) {
			request.addHeader(SecurityConstants.JWT_HEADER, authorization);
		}
		return request;
	}

	private MockFilterChain validar(String ruta, String authorization) throws Exception {
		MockFilterChain chain = new MockFilterChain();
		validator.doFilter(peticion(ruta, authorization), new MockHttpServletResponse(), chain);
		return chain;
	}

	private static Authentication autenticacionActual() {
		return SecurityContextHolder.getContext().getAuthentication();
	}

	/** Lo que haría el login: usuario autenticado por Basic que pasa por el generador. */
	private String tokenEmitidoPorElLogin() throws Exception {
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, null,
				AuthorityUtils.createAuthorityList("ROLE_CUSTOMER")));
		MockHttpServletResponse response = new MockHttpServletResponse();
		generator.doFilter(peticion(LOGIN, null), response, new MockFilterChain());
		SecurityTestUtils.logout();
		return response.getHeader(SecurityConstants.JWT_HEADER);
	}

	// ---------- JwtTokenValidatorFilter ----------

	@Test
	void validar_sinCabecera_noAutentica() throws Exception {
		validar(OTRA_RUTA, null);

		assertNull(autenticacionActual());
	}

	@Test
	void validar_sinCabecera_continuaLaCadena() throws Exception {
		MockFilterChain chain = validar(OTRA_RUTA, null);

		assertNotNull(chain.getRequest());
	}

	@Test
	void validar_tokenValidoConBearer_autenticaAlUsuarioDelToken() throws Exception {
		validar(OTRA_RUTA, "Bearer " + tokenValido());

		assertEquals(EMAIL, autenticacionActual().getName());
	}

	@Test
	void validar_tokenValidoConBearer_cargaLasAutoridadesDelToken() throws Exception {
		validar(OTRA_RUTA, "Bearer " + tokenValido());

		assertEquals(List.of("ROLE_CUSTOMER"),
				AuthorityUtils.authorityListToSet(autenticacionActual().getAuthorities()).stream().toList());
	}

	@Test
	void validar_tokenValidoConBearer_continuaLaCadena() throws Exception {
		MockFilterChain chain = validar(OTRA_RUTA, "Bearer " + tokenValido());

		assertNotNull(chain.getRequest());
	}

	@Test
	void validar_tokenFirmadoConOtraClave_lanzaBadCredentialsException() {
		String ajeno = token(clave("otra-clave-distinta-de-la-del-servidor-1234"),
				new Date(System.currentTimeMillis() + 60_000));

		assertThrows(BadCredentialsException.class, () -> validar(OTRA_RUTA, "Bearer " + ajeno));
	}

	@Test
	void validar_tokenCaducado_lanzaBadCredentialsException() {
		String caducado = token(clave(SecurityConstants.JWT_KEY), new Date(System.currentTimeMillis() - 1_000));

		assertThrows(BadCredentialsException.class, () -> validar(OTRA_RUTA, "Bearer " + caducado));
	}

	@Test
	void validar_tokenMalFormado_lanzaBadCredentialsException() {
		assertThrows(BadCredentialsException.class, () -> validar(OTRA_RUTA, "Bearer esto.no.es-un-jwt"));
	}

	// Límite: "Bearer" tiene 6 caracteres y el filtro hace substring(7).
	@Test
	void validar_cabeceraMasCortaQueElPrefijo_lanzaBadCredentialsException() {
		assertThrows(BadCredentialsException.class, () -> validar(OTRA_RUTA, "Bearer"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/staywell/admins/login", "/staywell/customers/login", "/staywell/hotels/login" })
	void validar_rutaDeLogin_noCompruebaLaCabecera(String ruta) {
		assertDoesNotThrow(() -> validar(ruta, "Bearer basura"));
	}

	// BUG-38: el login devuelve el token sin "Bearer " y el validador le quita 7 caracteres
	// sin mirar cuáles son, así que el token recibido no sirve tal cual.
	@Tag("bug")
	@Test
	void validar_tokenTalComoLoEmiteElLogin_autenticaAlUsuario() throws Exception {
		String emitido = tokenEmitidoPorElLogin();

		validar(OTRA_RUTA, emitido);

		assertEquals(EMAIL, autenticacionActual().getName());
	}

	// BUG-38: no se comprueba el prefijo; cualquier cosa de 7 caracteres delante vale.
	@Tag("bug")
	@Test
	void validar_prefijoDistintoDeBearer_lanzaBadCredentialsException() {
		assertThrows(BadCredentialsException.class, () -> validar(OTRA_RUTA, "Tokenn " + tokenValido()));
	}

	// BUG-38: AppConfig activa httpBasic, pero en una ruta que no es de login el validador
	// lee "Basic ..." como si fuera un JWT y corta la petición.
	@Tag("bug")
	@Test
	void validar_credencialesBasicFueraDelLogin_noLanzaExcepcion() {
		assertDoesNotThrow(() -> validar(OTRA_RUTA, "Basic Y2xpZW50ZUBzdGF5d2VsbC5jb206U2VjcmV0MUA="));
	}

	// ---------- JwtTokenGeneratorFilter ----------

	@Test
	void generar_loginConUsuarioAutenticado_emiteTokenEnLaCabecera() throws Exception {
		assertNotNull(tokenEmitidoPorElLogin());
	}

	@Test
	void generar_loginConUsuarioAutenticado_elTokenLlevaElUsuario() throws Exception {
		String emitido = tokenEmitidoPorElLogin();

		Object username = Jwts.parserBuilder().setSigningKey(clave(SecurityConstants.JWT_KEY)).build()
				.parseClaimsJws(emitido).getBody().get("username");

		assertEquals(EMAIL, username);
	}

	// Añadido tras PiTest: sobrevivía el mutante que hace que populateAuthorities devuelva "".
	@Test
	void generar_loginConUsuarioAutenticado_elTokenLlevaLasAutoridades() throws Exception {
		String emitido = tokenEmitidoPorElLogin();

		Object authorities = Jwts.parserBuilder().setSigningKey(clave(SecurityConstants.JWT_KEY)).build()
				.parseClaimsJws(emitido).getBody().get("authorities");

		assertEquals("ROLE_CUSTOMER", authorities);
	}

	@Test
	void generar_loginSinAutenticar_noEmiteToken() throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();

		generator.doFilter(peticion(LOGIN, null), response, new MockFilterChain());

		assertNull(response.getHeader(SecurityConstants.JWT_HEADER));
	}

	@Test
	void generar_rutaQueNoEsDeLogin_noEmiteToken() throws Exception {
		SecurityTestUtils.loginAsCustomer(EMAIL);
		MockHttpServletResponse response = new MockHttpServletResponse();

		generator.doFilter(peticion(OTRA_RUTA, null), response, new MockFilterChain());

		assertNull(response.getHeader(SecurityConstants.JWT_HEADER));
	}
}
