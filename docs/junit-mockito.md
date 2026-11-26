# Pruebas de unidad con JUnit 5 y Mockito

## Clasificación

Pruebas de **unidad**, **dinámicas**, de **caja negra** y **funcionales**: se ejecuta cada método de servicio por separado y se compara lo que devuelve (o la excepción que lanza, o lo que guarda) con lo que debería hacer según su contrato. Para aislar la clase, los DAO y el `PasswordEncoder` se sustituyen por mocks de Mockito, que además permiten comprobar los efectos (`verify(dao).save(...)`). Es el equivalente a la familia xUnit de los apuntes, con sus tres etapas: preparación, invocación y aserción.

## Luis

Clases: `CustomerServiceImpl`, `AdminServiceImpl`, `CustomDetailsService`. Mocks de Mockito para `CustomerDao`, `HotelDao`, `AdminDao`, `DeleteReasonDao` y `PasswordEncoder`; el usuario autenticado se simula con `SecurityTestUtils` (lo monta en `SecurityContextHolder`, que es lo que leen los `getCurrentLoggedIn*`).

Particiones de equivalencia y valores frontera por método (resumen; el detalle está en el Javadoc de cada clase de test):

- `registerCustomer`: email ya registrado como `Customer` | ya registrado como `Hotel` | contraseña de 7 caracteres (frontera inválida) | de 8 (frontera válida) | sin símbolo especial | con espacio en blanco | caso feliz (se guarda codificada, se devuelve el email).
- `updateName` / `updatePhone` / `updatePassword`: credenciales incorrectas | credenciales correctas con dato nuevo inválido (solo en `updatePassword`) | caso feliz (efecto en el DAO y mensaje de confirmación, en tests separados para que cada uno compruebe un solo aspecto).
- `deleteCustomer`: contraseña incorrecta | reserva con checkout = hoy (frontera, bloquea) | checkout = mañana (bloquea) | checkout = ayer (frontera, permite) | sin reservas (permite).
- `getToBeDeletedCustomers`: lista vacía (lanza excepción) | lista no vacía.
- `viewProfile`: cliente existe (devuelve perfil) | cliente autenticado no existe en BD (BUG-02).
- `registerAdmin`: email duplicado | caso feliz (contraseña codificada, rol asignado, valor de retorno).
- `CustomDetailsService.loadUserByUsername`: 4 particiones según qué `Optional` está presente (solo `Customer`, solo `Admin`, solo `Hotel`, ninguno).

38 tests en verde (29 + 4 + 5), 1 etiquetado `bug` (BUG-02). `mvn clean test -Dtest=CustomerServiceImplTest,AdminServiceImplTest,CustomDetailsServiceTest` desde `StayWell/`.

## Elías

Clases: `HotelServiceImpl` (`HotelServiceImplTest`) y `RoomServiceImpl` (`RoomServiceImplTest`). Mocks de Mockito para `HotelDao`, `CustomerDao`, `RoomDao`, `ReservationDao` y `PasswordEncoder`; el hotel o cliente autenticado se simula con `SecurityTestUtils`. Cada test comprueba una sola cosa: si un caso tiene que lanzar una excepción y además no guardar nada, son dos tests (`..._lanzaRoomException` y `..._noGuarda`), y los efectos se comprueban con `verify(dao).save(...)` o `verify(dao, never())...`. Las particiones completas están en el Javadoc de cada clase de test.

**HotelServiceImpl**

- `registerHotel`: email nuevo | ya usado por un cliente | ya usado por otro hotel; nombre libre en la ciudad | repetido en la misma ciudad; contraseña que cumple la política | débil (`123`, `password`, `Abcde1@` de 7 caracteres, con espacio final) (BUG-25); dirección presente | nula (BUG-26). En el caso válido se comprueba por separado que la contraseña se guarda codificada, que se asigna el rol `HOTEL`, el email y la lista de habitaciones vacía.
- `updateName`, `updatePhone`, `updateTelephone`, `updateHotelType`: credenciales correctas | incorrectas; hotel autenticado existe | no existe (BUG-22). En `updateHotelType`, el primer y el último valor del enum (`HOTEL` y `TINY_HOUSE`) como fronteras válidas, y `CASTLE`, `hotel` en minúsculas y la cadena vacía como inválidas (BUG-24).
- `updatePassword`: contraseña actual correcta | incorrecta; nueva contraseña de 8 caracteres válida (frontera) | de 7 (frontera inválida) | sin mayúscula | sin minúscula | sin dígito | sin símbolo | con espacio (BUG-21).
- `getHotelById`: id existente | inexistente.
- `getHotelsNearMe` y `getHotelsInCity`: 0 hoteles (excepción) | 1 (frontera) | varios; en `getHotelsNearMe`, además, cliente autenticado existe | no existe (BUG-23).

**RoomServiceImpl**

- `addRoom`: hotel autenticado existe | no existe; credenciales correctas | incorrectas; número libre | repetido. El repetido se prueba a los dos lados de la caché de `Integer`: 1 y 127 se detectan, 128 y 1000 no (BUG-27). En el caso válido se comprueba que se guarda con el número pedido, que queda enlazada al hotel y que se añade a su lista.
- `updateRoomType`: `AC` y `NON_AC` válidos | `SUITE` y `ac` inválidos (BUG-34).
- `updateNoOfPerson`: 1 (frontera mínima, igual que `@Min(1)` al crear) y 4 válidos | 0 y -1 (BUG-33) | `abc`, `2.5` y vacío no parseables (BUG-34).
- `updatePrice`: 100 (frontera, igual que `@Min(100)`) y 100.50 válidos | 99.99 y -1 (BUG-33) | `abc` (BUG-34) | habitación de otro hotel (BUG-32).
- `updateAvailable`: `true`, `false` y `TRUE` válidos | `yes`, `1` y `abc` (BUG-35).
- `removeRoom`: credenciales; id existente | inexistente | no numérico (BUG-34); sin reservas (se borra) | solo reservas `CLOSED` (se borra y se desenlazan) | alguna `BOOKED` (no se borra y se marca no disponible); habitación de otro hotel (BUG-32).
- `getAllAvailableRoomsByHotelId`: hotel existe | no existe; 0, 1 o varias habitaciones disponibles; reserva en otras fechas | con el mismo check-in | que contiene las fechas pedidas | contenida en ellas (BUG-29) | de otra habitación que empieza el día de salida (BUG-30); posición de la habitación reservada en la lista: penúltima | última o única (BUG-28); id de habitación 127 | 1000 en otra instancia (BUG-31).
- `getAllRoomsByHotel`: 0 habitaciones | 1 (frontera) | varias, incluidas las no disponibles.

En `mvn test` se ejecutan 51 casos de `HotelServiceImplTest` y 59 de `RoomServiceImplTest` (contando cada valor de los `@ParameterizedTest`). Los que demuestran bugs llevan `@Tag("bug")`: 16 ejecuciones en Hotel y 24 en Room, y todas fallan, que es lo esperado mientras el bug siga ahí. Desde `StayWell/`: `mvn test -Dtest=HotelServiceImplTest,RoomServiceImplTest`, y para los de bug `mvn test -Dgroups=bug -DexcludedTestGroups=none -Dtest=HotelServiceImplTest,RoomServiceImplTest`.

## Martín

Clases: `service/impl/ReservationServiceImpl` y los dos filtros JWT de `config`.

### ReservationServiceImpl

Test: `ReservationServiceImplTest`. Los DAO (`RoomDao`, `ReservationDao`, `CustomerDao`, `HotelDao`) son mocks y el usuario autenticado se simula con `SecurityTestUtils`. Los tests están agrupados con `@Nested` por método (`CreateReservation`, `CancelReservation`, `Queries`), con un solo assert o `verify` cada uno y el nombre `metodo_condicion_resultadoEsperado`.

Para las fechas se usa una base (hoy + 30 días) y en la habitación hay una reserva ya hecha del día 10 al 15. Contamos las estancias como `[entrada, salida)`: el día 15 queda libre para el siguiente.

Particiones de `createReservation`:
- habitación existe / no existe
- fechas respecto a la reserva existente: disjunta antes (3-6), mismo check-in (10-x), dentro (12-14), empieza dentro y acaba fuera (12-20), empieza antes y acaba dentro (8-12), la contiene (8-20), disjunta después (20-25)
- habitación disponible / no disponible
- número de personas dentro de la capacidad / por encima
- cliente autenticado existe / no existe en la BD

Valores límite que nos parecieron más importantes:
- 5-10: sale el mismo día que entra la existente. Tiene que aceptarse.
- 15-18: entra el día que sale la existente. Tiene que aceptarse.
- 14-18: comparte una sola noche. Tiene que rechazarse.
- personas = capacidad (2) se acepta, capacidad + 1 (3) no.
- checkout = checkin, cero noches.

En `cancelReservation`: reserva existe / no existe, propia / de otro cliente, y check-in ayer, hoy y mañana (solo se puede cancelar con un día de antelación, así que hoy es la frontera). En las consultas (`getAllReservationsOfHotel`, `...OfCustomer`, `getReservationById`): lista vacía / con datos y existe / no existe.

En el camino correcto no nos quedamos en "no lanza excepción". Con un `ArgumentCaptor` se mira la reserva que se guarda (fechas, personas, pago, estado `BOOKED`) y en tests separados que queda enlazada a la habitación, al hotel y al cliente. Al cancelar comprobamos que se quita solo esa reserva: una segunda reserva del mismo cliente se mantiene.

Resultado: 41 tests en verde y 14 con `@Tag("bug")` que fallan.

Para lanzar solo esta clase hay que poner el asterisco por las clases anidadas: `mvn test "-Dtest=ReservationServiceImplTest*"`. Sin él, surefire no encuentra los `@Nested`.

### Filtros JWT

Test: `config/JwtFiltersTest`. Los escribimos al ver en JaCoCo que `JwtTokenValidatorFilter` tenía 7 de 19 líneas sin cubrir (ver `jacoco.md`). No hace falta levantar Spring: se llama a `doFilter` con `MockHttpServletRequest` y `MockFilterChain`.

- Validador. Cabecera ausente, `Bearer` + token válido, token firmado con otra clave, caducado, mal formado, y `"Bearer"` a secas (6 caracteres, justo uno menos de lo que corta el `substring(7)`). Además, ruta de login, donde el filtro no actúa, frente a cualquier otra ruta.
- Generador. Login con usuario autenticado, sin autenticar, y una ruta que no es de login.

Resultado: 16 en verde y 3 `bug`. Los dos filtros quedan con todas sus líneas y ramas cubiertas.

## Bugs encontrados

- Martín: #5, #6, #8, #9, #10 y #11 (`ReservationServiceImpl`) y #38 (filtros JWT). El detalle está en `BUGS.md`.

## Limitaciones

- Martín: al usar mocks no se prueba la consulta real de `updateReservationStatus`; solo se comprueba que se llama antes de buscar solapamientos. Las fechas dependen de `LocalDate.now()`, así que si se ejecutasen justo a medianoche podría cambiar el día entre el arrange y la llamada. No nos ha pasado, pero es posible.
