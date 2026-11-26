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

## Bugs encontrados

## Limitaciones
