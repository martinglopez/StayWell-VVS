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

`HotelServiceIntegrationTest` (13 tests) y `RoomServiceIntegrationTest` (11 tests, más 3 ejecuciones `bug`). Usan `@DataJpaTest` + `@ActiveProfiles("test")` igual que los de Luis, pero lo que se prueba es el **servicio** real (`@Import(HotelServiceImpl.class)` / `RoomServiceImpl.class`) trabajando con los DAO reales sobre H2. Los datos se preparan con `TestEntityManager` y después de cada operación se hace `flush()` + `clear()` para leer de la base de datos y no de la caché de Hibernate.

Qué aporta respecto a los tests con Mockito, donde soy yo quien decide lo que devuelve cada DAO:

- **Las consultas JPQL de verdad.** `registerHotel` con el mismo nombre en la misma ciudad se rechaza, pero en otra ciudad se registra: eso solo se puede ver si `getHotelByNameAndCity` filtra bien por los dos campos. `getHotelsInCity` y `getHotelsNearMe` devuelven solo los hoteles de la ciudad pedida aunque haya hoteles en otras.
- **Las actualizaciones `@Modifying`.** `updateName`, `updateHotelType` y `updatePrice` hacen el `UPDATE` directamente en la base de datos; se comprueba volviendo a leer la entidad. También que con credenciales incorrectas no se toca nada.
- **BCrypt real** (con coste 4 para que sea rápido). `registerHotel` guarda un hash con el que `matches` valida la contraseña original, y después de `updatePassword` la nueva contraseña sirve para autenticarse.
- **`CURDATE()` en `getPendingReservationsOfHotel`.** Una reserva que ya terminó (checkout ayer) no cuenta como pendiente y no quita la habitación, aunque coincida el check-in.
- **Borrados.** `removeRoom` sin reservas hace desaparecer la habitación de la base de datos; con una reserva `BOOKED` la habitación sigue ahí, marcada como no disponible.
- **BUG-27 con datos reales.** Con un mock podría parecer que el `==` de `addRoom` falla solo porque el test construye los objetos de una manera concreta. Aquí los números se leen de H2 y Hibernate crea objetos `Integer` nuevos: con 127 se detecta el duplicado y con 128 no. Así se ve que el bug pasa en ejecución real.
- **BUG-29 con datos reales.** Una reserva guardada que contiene las fechas pedidas no excluye la habitación.

Desde `StayWell/`: `mvn test -Dtest=HotelServiceIntegrationTest,RoomServiceIntegrationTest`.

## Martín

## Bugs encontrados

## Limitaciones
