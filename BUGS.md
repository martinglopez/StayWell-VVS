# Defectos encontrados

Cada fallo real que encontramos con un test o con una herramienta se apunta aquí. El ID coincide con el número de la issue en GitHub (BUG-05 es la issue #5).

Los tests que lo demuestran llevan `@Tag("bug")` (en ArchUnit, `@ArchTag("bug")`) y un comentario `// BUG-XX`. Comprueban el comportamiento correcto, así que fallan mientras el defecto siga ahí. Para que el build normal no se rompa, `mvn test` no los ejecuta. Para lanzarlos (desde `StayWell/`):

```
mvn test -Dgroups=bug -DexcludedTestGroups=none
```

| ID | Clase / línea | Descripción | Detectado por (test) | Herramienta | Autor |
|----|---------------|-------------|----------------------|-------------|-------|
| BUG-01 | `controller/LoginController.java:34,41,48` | El controlador accede directamente a los DAO (`AdminDao`, `CustomerDao`, `HotelDao`) sin pasar por la capa de servicios. | `LayeredArchitectureTest.controllersServicesAndRepositoriesRespectTheirLayers` | ArchUnit | Luis |
| BUG-02 | `service/impl/CustomerServiceImpl.java:163` | `getCurrentLoggedInCustomer()` hace `customerDao.findByEmail(email).get()` sin comprobar presencia: si el usuario autenticado no tiene `Customer` asociado, lanza `NoSuchElementException` en vez de una excepción de dominio (`CustomerException`). | `CustomerServiceImplTest.viewProfile_clienteAutenticadoNoExisteEnBD_deberiaLanzarCustomerException` | JUnit 5 + Mockito | Luis |
| BUG-03 | paquetes `dto` / `model` | Ciclo de dependencias entre paquetes: varios DTOs de `dto.request`/`dto.response` referencian `model.Address`, y `model.Reservation` referencia `dto.Payment` (campo `@Embeddable`). | `DesignRulesTest.noCyclesBetweenTopLevelPackages` | ArchUnit | Luis |
| BUG-04 | `exception/GlobalExceptionHandler.java:20` | `myInvalidDataExpHandler` llama a `me.getBindingResult().getFieldError().getDefaultMessage()`; si el error de validación es a nivel de objeto (sin `FieldError`, p.ej. una `@AssertTrue` de clase), `getFieldError()` devuelve `null` y el propio manejador de excepciones lanza `NullPointerException` en vez de devolver una respuesta de error controlada. | `GlobalExceptionHandlerTest.myInvalidDataExpHandler_errorDeValidacionANivelDeClase_noDeberiaLanzarNullPointerException` | SpotBugs (`NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE`) + JUnit 5 | Luis |
| BUG-39 | `service/impl/HotelServiceImpl.java:155,157` | `getHotelsNearMe` deja `System.out.println(111)` / `System.out.println(222)`: trazas de depuración olvidadas en código de producción. | `HotelServiceImplConsoleOutputTest.getHotelsNearMe_ejecucionCorrecta_noEscribeNadaEnLaSalidaEstandar` | CheckStyle (regla propia `checkstyle-staywell.xml`, `RegexpSinglelineJava`) + JUnit 5 | Luis |
