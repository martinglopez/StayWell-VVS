package com.staywell.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.enums.Role;
import com.staywell.exception.AdminException;
import com.staywell.model.Admin;
import com.staywell.repository.AdminDao;

/**
 * registerAdmin: unico metodo, una sola particion funcional: email ya
 * registrado (invalida) frente a email nuevo (valida). No hay valores
 * frontera relevantes (no hay validacion de formato/longitud en el servicio).
 */
@ExtendWith(MockitoExtension.class)
class AdminServiceImplTest {

	@Mock
	private AdminDao adminDao;
	@Mock
	private PasswordEncoder passwordEncoder;

	private AdminServiceImpl service;

	private static final String EMAIL = "admin@staywell.com";

	private void initService() {
		service = new AdminServiceImpl(adminDao, passwordEncoder);
	}

	@Test
	void registerAdmin_emailYaRegistrado_lanzaAdminException() {
		initService();
		Admin existing = new Admin();
		existing.setEmail(EMAIL);
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.of(existing));
		Admin request = newAdminRequest(EMAIL, "raw-password");

		assertThrows(AdminException.class, () -> service.registerAdmin(request));
	}

	@Test
	void registerAdmin_emailNuevo_guardaConPasswordCodificada() {
		initService();
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode("raw-password")).thenReturn("hash-encoded");
		Admin request = newAdminRequest(EMAIL, "raw-password");
		when(adminDao.save(request)).thenReturn(request);

		service.registerAdmin(request);

		verify(adminDao).save(argThat(a -> "hash-encoded".equals(a.getPassword())));
	}

	@Test
	void registerAdmin_emailNuevo_asignaRolAdmin() {
		initService();
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode("raw-password")).thenReturn("hash-encoded");
		Admin request = newAdminRequest(EMAIL, "raw-password");
		when(adminDao.save(request)).thenReturn(request);

		service.registerAdmin(request);

		verify(adminDao).save(argThat(a -> a.getRole() == Role.ROLE_ADMIN));
	}

	@Test
	void registerAdmin_emailNuevo_devuelveElAdminPersistido() {
		initService();
		when(adminDao.findByEmail(EMAIL)).thenReturn(Optional.empty());
		when(passwordEncoder.encode("raw-password")).thenReturn("hash-encoded");
		Admin request = newAdminRequest(EMAIL, "raw-password");
		Admin persisted = newAdminRequest(EMAIL, "hash-encoded");
		persisted.setAdminId(7);
		when(adminDao.save(request)).thenReturn(persisted);

		Admin result = service.registerAdmin(request);

		assertSame(persisted, result);
	}

	private static Admin newAdminRequest(String email, String password) {
		Admin admin = new Admin();
		admin.setName("Admin Principal");
		admin.setEmail(email);
		admin.setMobile("611223344");
		admin.setPassword(password);
		return admin;
	}

	private static <T> T argThat(org.mockito.ArgumentMatcher<T> matcher) {
		return org.mockito.Mockito.argThat(matcher);
	}
}
