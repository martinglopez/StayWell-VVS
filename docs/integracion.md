# Pruebas de integración

## Clasificación

## Luis

Tests de repositorio con `@DataJpaTest` + `@ActiveProfiles("test")` (H2 en memoria, `MODE=MySQL`): `AdminDaoTest`, `CustomerDaoTest`, `HotelDaoTest`, `RoomDaoTest`, `ReservationDaoTest` (31 tests). A diferencia de los tests con Mockito, aquí no se sustituye nada: se persisten entidades reales con `TestEntityManager` y se comprueba el comportamiento real de las `@Query` propias de cada DAO contra una base de datos real (aunque en memoria).

Lo más relevante para diseñar los casos:

- `getHotelByCity` / `getHotelByNameAndCity`: ciudad con hoteles / sin hoteles, y un caso específico para comprobar que el `AND` de `getHotelByNameAndCity` realmente filtra por los dos campos (mismo nombre, ciudad distinta → no debe encontrarlo).
- `ReservationDao.updateReservationStatus`: usa `CURDATE()`, una función específica de MySQL; había que comprobar que H2 en `MODE=MySQL` la soporta de verdad, y sobre todo la **frontera del checkout = hoy**: una reserva con checkout hoy no se cierra (solo las estrictamente anteriores), que es justo lo contrario de lo que haría un `<=` mal puesto.
- `getPendingReservationsOfHotel`: mismo tipo de frontera (checkout hoy o futuro = pendiente; checkout ayer = no pendiente).
- El resto de `set*` (`setCustomerEmail`, `setHotelPassword`, `setRoomType`...) son `@Modifying` + `@Query`: se comprueban leyendo la entidad otra vez después de `entityManager.flush()` + `entityManager.clear()`, porque al ser una query de actualización en bloque no tocan el objeto que ya tenías en memoria.

`mvn clean test -Dtest=AdminDaoTest,CustomerDaoTest,HotelDaoTest,RoomDaoTest,ReservationDaoTest` desde `StayWell/`.

## Elías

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

Resultado: 105 tests en verde y 29 `bug`.

| Clase | Verde | `bug` |
|---|---|---|
| `AdminControllerTest` | 4 | 3 |
| `CustomerControllerTest` | 17 | 6 |
| `HotelControllerTest` | 21 | 4 |
| `LoginControllerTest` | 7 | 5 |
| `LogoutControllerTest` | 7 | 0 |
| `ReservationControllerTest` | 23 | 7 |
| `RoomControllerTest` | 26 | 4 |

Más adelante añadimos tests a partir de los mutantes que sobrevivían en PiTest; están explicados en `pitest.md`.

## Bugs encontrados

- Martín: #7 y #12 (faltan `@Valid`), #13, #14, #15 y #20 (seguridad por rol), #16 (302 en vez de 200), #17 (el login devuelve el hash de la contraseña), #18 (recursión infinita en el JSON) y #19 (login fallido devuelve 400).

## Limitaciones

- Martín: con el servicio mockeado no hay una prueba de punta a punta (HTTP, servicio y BD a la vez); eso lo cubren por partes los tests de servicio con H2. La rama de `LogoutController` para un usuario sin autenticar no se puede alcanzar por HTTP, porque la seguridad corta antes con 401 (ver `jacoco.md`).
