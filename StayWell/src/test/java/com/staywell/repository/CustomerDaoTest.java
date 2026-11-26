package com.staywell.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import com.staywell.enums.Role;
import com.staywell.model.Customer;

/**
 * Particiones: email existente / inexistente; toBeDeleted=true / false (la
 * query debe filtrar, no devolver todos). Los set* se comprueban releyendo la
 * entidad tras limpiar el contexto de persistencia (son @Modifying, no tocan
 * el objeto en memoria).
 */
@DataJpaTest
@ActiveProfiles("test")
class CustomerDaoTest {

	@Autowired
	private CustomerDao customerDao;
	@Autowired
	private TestEntityManager entityManager;

	@Test
	void findByEmail_clienteExistente_loEncuentra() {
		Customer customer = persistCustomer("existe@staywell.com");

		Optional<Customer> result = customerDao.findByEmail("existe@staywell.com");

		assertThat(result).contains(customer);
	}

	@Test
	void findByEmail_clienteInexistente_devuelveOptionalVacio() {
		Optional<Customer> result = customerDao.findByEmail("fantasma@staywell.com");

		assertThat(result).isEmpty();
	}

	@Test
	void findByToBeDeleted_devuelveSoloLosMarcadosParaBorrado() {
		Customer marcado = persistCustomer("borrar@staywell.com");
		marcado.setToBeDeleted(true);
		entityManager.persistAndFlush(marcado);
		persistCustomer("normal@staywell.com");

		List<Customer> result = customerDao.findByToBeDeleted(true);

		assertThat(result).extracting(Customer::getEmail).containsExactly("borrar@staywell.com");
	}

	@Test
	void setCustomerEmail_actualizaElNombreDelCliente() {
		Customer customer = persistCustomer("nombre@staywell.com");

		customerDao.setCustomerEmail(customer.getCustomerId(), "Nombre Nuevo");
		entityManager.flush();
		entityManager.clear();

		Customer actualizado = entityManager.find(Customer.class, customer.getCustomerId());
		assertThat(actualizado.getName()).isEqualTo("Nombre Nuevo");
	}

	@Test
	void setCustomerPassword_actualizaLaPasswordDelCliente() {
		Customer customer = persistCustomer("pass@staywell.com");

		customerDao.setCustomerPassword(customer.getCustomerId(), "nuevo-hash");
		entityManager.flush();
		entityManager.clear();

		Customer actualizado = entityManager.find(Customer.class, customer.getCustomerId());
		assertThat(actualizado.getPassword()).isEqualTo("nuevo-hash");
	}

	@Test
	void setCustomerPhone_actualizaElTelefonoDelCliente() {
		Customer customer = persistCustomer("tel@staywell.com");

		customerDao.setCustomerPhone(customer.getCustomerId(), "699887766");
		entityManager.flush();
		entityManager.clear();

		Customer actualizado = entityManager.find(Customer.class, customer.getCustomerId());
		assertThat(actualizado.getPhone()).isEqualTo("699887766");
	}

	private Customer persistCustomer(String email) {
		Customer customer = new Customer();
		customer.setName("Nombre");
		customer.setEmail(email);
		customer.setPassword("hash");
		customer.setPhone("611223344");
		customer.setRole(Role.ROLE_CUSTOMER);
		customer.setRegistrationDateTime(LocalDateTime.now());
		customer.setToBeDeleted(false);
		return entityManager.persistFlushFind(customer);
	}
}
