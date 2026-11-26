# Defectos encontrados

Cada fallo real que encontramos con un test o con una herramienta se apunta aquí. El ID coincide con el número de la issue en GitHub (BUG-05 es la issue #5).

Los tests que lo demuestran llevan `@Tag("bug")` (en ArchUnit, `@ArchTag("bug")`) y un comentario `// BUG-XX`. Comprueban el comportamiento correcto, así que fallan mientras el defecto siga ahí. Para que el build normal no se rompa, `mvn test` no los ejecuta. Para lanzarlos (desde `StayWell/`):

```
mvn test -Dgroups=bug -DexcludedTestGroups=none
```

| ID | Clase / línea | Descripción | Detectado por (test) | Herramienta | Autor |
|----|---------------|-------------|----------------------|-------------|-------|
| BUG-05 | `service/impl/ReservationServiceImpl.java:56-62` | `createReservation` permite reservas solapadas: `checkOut` se asigna con `getCheckinDate()` y las cuatro comparaciones usan `r.getCheckinDate()` en ambos extremos (`isAfter(x) && isBefore(x)` nunca es cierto). Solo se rechaza si coincide el día de entrada; p. ej. existente 10–15 y nueva 12–20 se acepta. | `ReservationServiceImplTest.createReservation_fechasSolapadas_lanzaReservationException`; `ReservationOverlapPropertyTest` (contraejemplo mínimo: existente [2, 3), nueva [1, 3)) | JUnit 5 + Mockito; jqwik | Martín |
| BUG-06 | `service/impl/ReservationServiceImpl.java:154,159` | `getCurrentLoggedInHotel` / `getCurrentLoggedInCustomer` hacen `Optional.get()` sin comprobar: si el usuario autenticado no existe en BD se lanza `NoSuchElementException` en vez de `HotelException` / `CustomerException`. | `ReservationServiceImplTest.createReservation_clienteAutenticadoInexistente_lanzaCustomerException`, `cancelReservation_clienteAutenticadoInexistente_lanzaCustomerException`, `getAllReservationsOfHotel_hotelAutenticadoInexistente_lanzaHotelException` | JUnit 5 + Mockito | Martín |
| BUG-08 | `service/impl/ReservationServiceImpl.java:42-86` | `createReservation` no comprueba `room.getAvailable()`: se puede reservar una habitación que `RoomServiceImpl.removeRoom` marcó como no disponible "for future bookings". | `ReservationServiceImplTest.createReservation_habitacionNoDisponible_lanzaRoomException` | JUnit 5 + Mockito | Martín |
| BUG-09 | `service/impl/ReservationServiceImpl.java:42-86` | `createReservation` no compara `noOfPerson` con la capacidad de la habitación: se aceptan reservas para más personas de las que caben (3 en una habitación de 2). | `ReservationServiceImplTest.createReservation_masPersonasQueLaCapacidad_lanzaReservationException` | JUnit 5 + Mockito | Martín |
| BUG-10 | `service/impl/ReservationServiceImpl.java:42-86` | `createReservation` no comprueba que el checkout sea posterior al checkin: se guardan reservas de cero noches o con las fechas invertidas. | `ReservationServiceImplTest.createReservation_checkoutNoPosteriorAlCheckin_lanzaReservationException` | JUnit 5 + Mockito | Martín |
| BUG-11 | `service/impl/ReservationServiceImpl.java:89-124` | `cancelReservation` no comprueba que la reserva sea del cliente autenticado: cualquier cliente puede cancelar reservas ajenas conociendo su id. | `ReservationServiceImplTest.cancelReservation_reservaDeOtroCliente_lanzaReservationException` | JUnit 5 + Mockito | Martín |
