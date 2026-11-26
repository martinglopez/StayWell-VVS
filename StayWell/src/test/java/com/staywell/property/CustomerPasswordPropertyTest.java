package com.staywell.property;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.CustomerRequest;
import com.staywell.enums.Gender;
import com.staywell.exception.CustomerException;
import com.staywell.model.Address;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.DeleteReasonDao;
import com.staywell.repository.HotelDao;
import com.staywell.service.impl.CustomerServiceImpl;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Propiedad (no ejemplos sueltos): para cualquier cadena ASCII imprimible,
 * registerCustomer() la acepta como contrasena si y solo si cumple, de forma
 * independiente del codigo de produccion, la politica anunciada: longitud >= 8,
 * al menos una minuscula, una mayuscula, un digito, un simbolo de @#$%^&+= y sin
 * espacios en blanco. El oraculo se reimplementa aqui a mano (no se reutiliza el
 * regex de CustomerServiceImpl) para no "copiar el bug" del propio codigo bajo
 * prueba.
 */
class CustomerPasswordPropertyTest {

	@Property
	void registerCustomer_aceptaLaPasswordSiiCumpleLaPoliticaDeSeguridad(@ForAll("passwordsAscii") String password) {
		CustomerDao customerDao = mock(CustomerDao.class);
		HotelDao hotelDao = mock(HotelDao.class);
		PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
		DeleteReasonDao deleteReasonDao = mock(DeleteReasonDao.class);
		when(customerDao.findByEmail(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());
		CustomerServiceImpl service = new CustomerServiceImpl(customerDao, hotelDao, passwordEncoder, deleteReasonDao);
		CustomerRequest request = new CustomerRequest("Nombre", "propiedad@staywell.com", password.toCharArray(),
				"611223344", Gender.MALE, LocalDate.of(1995, 5, 20),
				new Address("Calle Falsa 123", "Coruna", "Galicia", "15001", "Espana"));

		boolean esperadoValida = cumplePoliticaDeContrasena(password);
		boolean aceptada;
		try {
			service.registerCustomer(request);
			aceptada = true;
		} catch (CustomerException e) {
			aceptada = false;
		}

		assertThat(aceptada).isEqualTo(esperadoValida);
	}

	@Provide
	Arbitrary<String> passwordsAscii() {
		return Arbitraries.strings().withCharRange((char) 32, (char) 126).ofMinLength(0).ofMaxLength(20);
	}

	private static boolean cumplePoliticaDeContrasena(String password) {
		if (password.length() < 8) {
			return false;
		}
		boolean hasDigit = password.chars().anyMatch(Character::isDigit);
		boolean hasLower = password.chars().anyMatch(Character::isLowerCase);
		boolean hasUpper = password.chars().anyMatch(Character::isUpperCase);
		boolean hasSymbol = password.chars().anyMatch(c -> "@#$%^&+=".indexOf(c) >= 0);
		boolean hasWhitespace = password.chars().anyMatch(Character::isWhitespace);
		return hasDigit && hasLower && hasUpper && hasSymbol && !hasWhitespace;
	}
}
