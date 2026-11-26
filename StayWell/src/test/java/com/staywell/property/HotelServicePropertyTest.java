package com.staywell.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.staywell.dto.request.HotelRequest;
import com.staywell.dto.request.UpdatePasswordRequest;
import com.staywell.enums.HotelType;
import com.staywell.model.Address;
import com.staywell.model.Hotel;
import com.staywell.repository.CustomerDao;
import com.staywell.repository.HotelDao;
import com.staywell.service.impl.HotelServiceImpl;
import com.staywell.support.SecurityTestUtils;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tag;
import net.jqwik.api.lifecycle.AfterTry;

/**
 * Propiedades de la política de contraseñas de {@link HotelServiceImpl} con jqwik.
 *
 * <p>Política (oráculo independiente de la expresión regular del código): longitud >= 8, al menos un
 * dígito, una minúscula, una mayúscula, un símbolo de {@code @#$%^&+=} y ningún espacio en blanco.
 * Las contraseñas se generan sobre un alfabeto que mezcla todas esas clases, más espacios y símbolos
 * que no cuentan ({@code !*}), para que aparezcan tanto válidas como inválidas.
 *
 * <ul>
 * <li><b>updatePassword</b>: la nueva contraseña se guarda si y solo si cumple la política (se cumple).</li>
 * <li><b>registerHotel</b>: el registro se acepta si y solo si la contraseña cumple la política (BUG-25:
 * jqwik encuentra una contraseña débil aceptada).</li>
 * </ul>
 */
class HotelServicePropertyTest {

	private static final String EMAIL = "hotel@staywell.com";
	private static final String SYMBOLS = "@#$%^&+=";

	@AfterTry
	void logout() {
		SecurityTestUtils.logout();
	}

	@Provide
	Arbitrary<String> passwords() {
		return Arbitraries.strings().withChars("aAzZ09" + SYMBOLS + " !*").withCharRange('a', 'f')
				.withCharRange('A', 'F').withCharRange('0', '3').ofMinLength(0).ofMaxLength(14);
	}

	static boolean meetsPolicy(String p) {
		return p.length() >= 8 && p.chars().anyMatch(Character::isDigit) && p.chars().anyMatch(Character::isLowerCase)
				&& p.chars().anyMatch(Character::isUpperCase) && p.chars().anyMatch(c -> SYMBOLS.indexOf(c) >= 0)
				&& p.chars().noneMatch(Character::isWhitespace);
	}

	private static boolean invoked(Object mock, String methodName) {
		return mockingDetails(mock).getInvocations().stream()
				.anyMatch(i -> i.getMethod().getName().equals(methodName));
	}

	@Property
	void updatePassword_nuevaContrasena_seGuardaSiYSoloSiCumpleLaPolitica(@ForAll("passwords") String newPassword) {
		HotelDao hotelDao = mock(HotelDao.class);
		PasswordEncoder encoder = mock(PasswordEncoder.class);
		when(hotelDao.findByHotelEmail(EMAIL))
				.thenReturn(Optional.of(Hotel.builder().hotelId(1L).hotelEmail(EMAIL).password("enc").build()));
		when(encoder.matches(anyString(), any())).thenReturn(true);
		SecurityTestUtils.loginAsHotel(EMAIL);
		HotelServiceImpl service = new HotelServiceImpl(hotelDao, mock(CustomerDao.class), encoder);

		try {
			service.updatePassword(new UpdatePasswordRequest(newPassword.toCharArray(), "Old1@pass".toCharArray()));
		} catch (RuntimeException rejected) {
			// se ignora
		}

		assertEquals(meetsPolicy(newPassword), invoked(hotelDao, "setHotelPassword"));
	}

	// BUG-25: registerHotel no valida la contraseña.
	@Tag("bug")
	@Property
	void registerHotel_contrasena_seAceptaSiYSoloSiCumpleLaPolitica(@ForAll("passwords") String password) {
		HotelDao hotelDao = mock(HotelDao.class);
		CustomerDao customerDao = mock(CustomerDao.class);
		when(customerDao.findByEmail(anyString())).thenReturn(Optional.empty());
		when(hotelDao.findByHotelEmail(anyString())).thenReturn(Optional.empty());
		when(hotelDao.getHotelByNameAndCity(anyString(), anyString())).thenReturn(Optional.empty());
		HotelServiceImpl service = new HotelServiceImpl(hotelDao, customerDao, mock(PasswordEncoder.class));
		HotelRequest request = new HotelRequest("Atlantico", EMAIL, "600000000", "981000000",
				password.toCharArray(), new Address("Rua 1", "Coruna", "Galicia", "15001", "Spain"), HotelType.HOTEL,
				List.of());

		try {
			service.registerHotel(request);
		} catch (RuntimeException rejected) {
			// se ignora
		}

		assertEquals(meetsPolicy(password), invoked(hotelDao, "save"));
	}

	/** Frontera: 8 caracteres válida, 7 inválida. */
	@Property(tries = 1)
	void oraculo_valoresFrontera_coincidenConLaPolitica() {
		assertEquals(List.of(true, false, false), List.of(meetsPolicy("Abcdef1@"), meetsPolicy("Abcde1@"),
				meetsPolicy("Abcdef1@ ")));
	}
}
