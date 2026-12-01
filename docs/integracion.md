# Pruebas de integración

## Clasificación

Pruebas de **integración**, **dinámicas**, de **caja negra** y **funcionales**. Ya no se prueba una clase sola con todo lo demás simulado, sino varias piezas reales trabajando juntas, y se comprueba lo que sale por su interfaz. Cada uno lo hizo a una altura distinta: los repositorios contra una base de datos H2 (Luis), los servicios junto con los repositorios reales (Elías) y la capa web con la seguridad, la validación y el manejo de errores reales (Martín).

## Luis

Tests de repositorio con `@DataJpaTest` + `@ActiveProfiles("test")` (H2 en memoria, `MODE=MySQL`): `AdminDaoTest`, `CustomerDaoTest`, `HotelDaoTest`, `RoomDaoTest`, `ReservationDaoTest` (31 tests). A diferencia de los tests con Mockito, aquí no se sustituye nada: se persisten entidades reales con `TestEntityManager` y se comprueba el comportamiento real de las `@Query` propias de cada DAO contra una base de datos real (aunque en memoria).

Lo más relevante para diseñar los casos:

- `getHotelByCity` / `getHotelByNameAndCity`: ciudad con hoteles / sin hoteles, y un caso específico para comprobar que el `AND` de `getHotelByNameAndCity` realmente filtra por los dos campos (mismo nombre, ciudad distinta → no debe encontrarlo).
- `ReservationDao.updateReservationStatus`: usa `CURDATE()`, una función específica de MySQL; había que comprobar que H2 en `MODE=MySQL` la soporta de verdad, y sobre todo la **frontera del checkout = hoy**: una reserva con checkout hoy no se cierra (solo las estrictamente anteriores), que es justo lo contrario de lo que haría un `<=` mal puesto.
- `getPendingReservationsOfHotel`: mismo tipo de frontera (checkout hoy o futuro = pendiente; checkout ayer = no pendiente).
- El resto de `set*` (`setCustomerEmail`, `setHotelPassword`, `setRoomType`...) son `@Modifying` + `@Query`: se comprueban leyendo la entidad otra vez después de `entityManager.flush()` + `entityManager.clear()`, porque al ser una query de actualización en bloque no tocan el objeto que ya tenías en memoria.

`mvn clean test -Dtest=AdminDaoTest,CustomerDaoTest,HotelDaoTest,RoomDaoTest,ReservationDaoTest` desde `StayWell/`.

## Elías

`HotelServiceIntegrationTest` (13 tests) y `RoomServiceIntegrationTest` (11 tests, más 3 ejecuciones `bug`). Usan `@DataJpaTest` + `@ActiveProfiles("test")` igual que los de Luis, pero lo que se prueba es el **servicio** real (`@Import(HotelServiceImpl.class)` / `RoomServiceImpl.class`) trabajando con los DAO reales sobre H2. Los datos se preparan con `TestEntityManager` y después de cada operación se hace `flush()` + `clear()` para leer de la base de datos y no de la caché de Hibernate.

Qué aporta respecto a los tests con Mockito, donde soy yo quien decide lo que devuelve cada DAO:

- **Las consultas JPQL de verdad.** `registerHotel` con el mismo nombre en la misma ciudad se rechaza, pero en otra ciudad se registra: eso solo se puede ver si `getHotelByNameAndCity` filtra bien por los dos campos. `getHotelsInCity` y `getHotelsNearMe` devuelven solo los hoteles de la ciudad pedida aunque haya hoteles en otras.
- **Las actualizaciones `@Modifying`.** `updateName`, `updateHotelType` y `updatePrice` hacen el `UPDATE` directamente en la base de datos; se comprueba volviendo a leer la entidad. También que con credenciales incorrectas no se toca nada.
- **BCrypt real** (con coste 4 para que sea rápido). `registerHotel` guarda un hash con el que `matches` valida la contraseña original, y después de `updatePassword` la nueva contraseña sirve para autenticarse.
- **`CURDATE()` en `getPendingReservationsOfHotel`.** Una reserva que ya terminó (checkout ayer) no cuenta como pendiente y no quita la habitación, aunque coincida el check-in.
- **Borrados.** `removeRoom` sin reservas hace desaparecer la habitación de la base de datos; con una reserva `BOOKED` la habitación sigue ahí, marcada como no disponible. Esto último se lee dentro de la transacción del test; con la transacción propia del servicio no se mantiene (BUG-47, en la sección de Martín).
- **BUG-27 con datos reales.** Con un mock podría parecer que el `==` de `addRoom` falla solo porque el test construye los objetos de una manera concreta. Aquí los números se leen de H2 y Hibernate crea objetos `Integer` nuevos: con 127 se detecta el duplicado y con 128 no. Así se ve que el bug pasa en ejecución real.
- **BUG-29 con datos reales.** Una reserva guardada que contiene las fechas pedidas no excluye la habitación.

Desde `StayWell/`: `mvn test -Dtest=HotelServiceIntegrationTest,RoomServiceIntegrationTest`.

## Martín

Tests de la capa web con `@WebMvcTest`: una clase por controlador en `controller/` (Admin, Customer, Hotel, Login, Logout, Reservation y Room).

Lo consideramos integración y no unidad porque en cada test trabajan juntas varias piezas reales:
- el controlador
- la cadena de seguridad de `AppConfig` (se importa con `@Import(AppConfig.class)`), incluidos los filtros JWT
- Bean Validation de los DTOs
- la serialización con Jackson
- `GlobalExceptionHandler`

Solo el servicio es un `@MockBean`. Se prueba por fuera, como lo haría un cliente HTTP: se manda la petición con MockMvc y se mira el código, el cuerpo y las cabeceras. El usuario se simula con `@WithMockUser(roles = ...)` de spring-security-test.

Antes de diseñar los casos de seguridad revisamos `AppConfig`. Solo tiene tres reglas por rol: `POST /rooms/add` para HOTEL, `PUT /customers/update` para CUSTOMER y `GET /customers/getToBeDeletedAccounts` para ADMIN. Todo lo demás solo pide estar autenticado. De ahí salieron varios de los bugs.

Particiones para cada endpoint:
- sin login (401) / con login
- rol que corresponde (2xx) / otro rol (debería ser 403)
- el servicio responde bien / lanza excepción de dominio (`GlobalExceptionHandler` devuelve 400 con el mensaje)
- datos válidos / inválidos (400 `Validation Error` y el servicio no se llama)

Valores límite de las validaciones:
- `RoomRequest.price` `@Min(100)`: 100 / 99
- `roomNumber` y `noOfPerson` `@Min(1)`: 1 / 0
- `Address.city` `@Size(min = 4)`: "Lugo" / "Vgo"
- `CustomerRequest.phone` `@Size(min = 10)`: 10 / 9 caracteres
- `ReservationRequest.checkinDate` `@FutureOrPresent`: hoy / ayer
- enums (`hotelType`, `roomType`): valor válido / ausente / inexistente ("CASTILLO")

Un detalle que nos costó encontrar: los filtros JWT deciden si actúan mirando `request.getServletPath()`, y MockMvc lo deja vacío. En los tests de login hay que ponerlo a mano (`.servletPath(...)`); si no, el filtro que genera el token no se ejecuta.

Resultado: 119 tests en verde y 29 `bug`.

| Clase | Verde | `bug` |
|---|---|---|
| `AdminControllerTest` | 4 | 3 |
| `CustomerControllerTest` | 21 | 6 |
| `HotelControllerTest` | 23 | 4 |
| `LoginControllerTest` | 10 | 5 |
| `LogoutControllerTest` | 9 | 0 |
| `ReservationControllerTest` | 25 | 7 |
| `RoomControllerTest` | 27 | 4 |

Incluye los tests que añadimos a partir de los mutantes que sobrevivían en PiTest; están explicados en `pitest.md`.

Aparte de la capa web está `integration/RoomServiceTransactionIntegrationTest` (1 test, `bug`). `@DataJpaTest` mete cada test en una transacción, el servicio se une a ella y los datos se leen antes del rollback, así que un cambio que en ejecución real se deshace parece guardado. Con `@Transactional(propagation = Propagation.NOT_SUPPORTED)` el servicio abre y cierra su propia transacción, y así se ve que `removeRoom` deshace el "no disponible" al lanzar la excepción. Como no hay rollback del test, los datos se borran en `@AfterEach`.

## Bugs encontrados

- Martín: #7 y #12 (faltan `@Valid`), #13, #14, #15 y #20 (seguridad por rol), #16 (302 en vez de 200), #17 (el login devuelve el hash de la contraseña), #18 (recursión infinita en el JSON), #19 (login fallido devuelve 400) y #47 (rollback en `removeRoom`).

## Limitaciones

- Martín: con el servicio mockeado no hay una prueba de punta a punta (HTTP, servicio y BD a la vez); eso lo cubren por partes los tests de servicio con H2. La rama de `LogoutController` para un usuario sin autenticar no se puede alcanzar por HTTP, porque la seguridad corta antes con 401; se prueba aparte, como unidad (ver `jacoco.md`).
