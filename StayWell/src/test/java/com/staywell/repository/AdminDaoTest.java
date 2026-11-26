package com.staywell.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.staywell.enums.Role;
import com.staywell.model.Admin;

/** Particion: email existente / inexistente. */
@DataJpaTest
@ActiveProfiles("test")
class AdminDaoTest {

	@Autowired
	private AdminDao adminDao;
	@Autowired
	private TestEntityManager entityManager;

	@Test
	void findByEmail_adminExistente_loEncuentra() {
		Admin admin = new Admin();
		admin.setName("Admin");
		admin.setEmail("admin@staywell.com");
		admin.setMobile("611223344");
		admin.setPassword("hash");
		admin.setRole(Role.ROLE_ADMIN);
		entityManager.persistAndFlush(admin);

		Optional<Admin> result = adminDao.findByEmail("admin@staywell.com");

		assertThat(result).contains(admin);
	}

	@Test
	void findByEmail_adminInexistente_devuelveOptionalVacio() {
		Optional<Admin> result = adminDao.findByEmail("fantasma@staywell.com");

		assertThat(result).isEmpty();
	}
}
