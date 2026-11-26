# Pruebas de unidad con JUnit 5 y Mockito

## Clasificación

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

## Bugs encontrados

## Limitaciones
