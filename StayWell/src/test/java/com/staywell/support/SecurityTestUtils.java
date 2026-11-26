package com.staywell.support;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.staywell.enums.Role;

/**
 * Simula un usuario autenticado en el SecurityContextHolder.
 * Los servicios obtienen el usuario actual con
 * SecurityContextHolder.getContext().getAuthentication().getName(),
 * así que basta con fijar el email aquí antes de llamar al servicio.
 */
public final class SecurityTestUtils {

	private SecurityTestUtils() {
	}

	public static void loginAs(String email, Role role) {
		UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
				email, null, List.of(new SimpleGrantedAuthority(role.name())));
		SecurityContextHolder.getContext().setAuthentication(auth);
	}

	public static void loginAsCustomer(String email) {
		loginAs(email, Role.ROLE_CUSTOMER);
	}

	public static void loginAsHotel(String email) {
		loginAs(email, Role.ROLE_HOTEL);
	}

	public static void loginAsAdmin(String email) {
		loginAs(email, Role.ROLE_ADMIN);
	}

	/** Llamar en @AfterEach para que un test no contamine al siguiente. */
	public static void logout() {
		SecurityContextHolder.clearContext();
	}
}
