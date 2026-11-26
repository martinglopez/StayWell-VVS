package com.staywell.exception;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * Hallazgo de SpotBugs (NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE): el propio
 * manejador global de excepciones de validacion puede lanzar una
 * NullPointerException si el error de validacion es a nivel de objeto (p.ej.
 * una @AssertTrue de clase), ya que getFieldError() devuelve null en ese caso.
 */
class GlobalExceptionHandlerTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	@Tag("bug")
	// BUG-04: ver BUGS.md. myInvalidDataExpHandler deberia devolver una respuesta
	// de error controlada tambien cuando el error de validacion no tiene FieldError
	// asociado (error a nivel de clase), en vez de propagar una NullPointerException.
	void myInvalidDataExpHandler_errorDeValidacionANivelDeClase_noDeberiaLanzarNullPointerException()
			throws NoSuchMethodException {
		BindingResult bindingResult = mock(BindingResult.class);
		when(bindingResult.getFieldError()).thenReturn(null); // error a nivel de objeto, sin FieldError

		Method dummyMethod = GlobalExceptionHandlerTest.class.getDeclaredMethod("dummyTargetMethod");
		MethodParameter methodParameter = new MethodParameter(dummyMethod, -1);
		MethodArgumentNotValidException ex = new MethodArgumentNotValidException(methodParameter, bindingResult);

		assertDoesNotThrow(() -> handler.myInvalidDataExpHandler(ex));
	}

	@SuppressWarnings("unused")
	private void dummyTargetMethod() {
	}
}
