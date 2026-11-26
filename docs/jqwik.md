# Pruebas basadas en propiedades con jqwik

## Clasificación

Pruebas **dinámicas**, de **caja negra** y **funcionales**, a nivel de **unidad**. La diferencia con JUnit es cómo se eligen los datos: en vez de ejemplos escogidos a mano, jqwik genera cientos de entradas aleatorias y comprueba una **propiedad** que se tiene que cumplir para todas. Es la "selección de datos aleatoria" de los apuntes, que complementa a las particiones y los valores límite. Cuando encuentra un fallo, reduce la entrada al contraejemplo más pequeño (*shrinking*).

## Luis

`CustomerPasswordPropertyTest`: comprueba que `registerCustomer` acepta una contraseña **si y solo si** cumple la política anunciada (longitud ≥ 8, al menos una mayúscula, una minúscula, un dígito, un símbolo de `@#$%^&+=` y sin espacios en blanco). Se genera una cadena ASCII imprimible aleatoria con `Arbitraries.strings().withCharRange(32, 126)` (1000 ejecuciones por defecto).

El punto importante del diseño: el oráculo que decide si la contraseña "debería" ser válida **no reutiliza el regex de `CustomerServiceImpl.matchesRegex`**, sino que se reimplementa a mano con `Character.isUpperCase`, `Character.isLowerCase`, etc. Si se hubiera reutilizado el mismo regex para generar la entrada y para comprobar la salida, un fallo en ese regex habría pasado desapercibido (el test habría estado de acuerdo consigo mismo). Con el oráculo independiente, el test sí sería capaz de detectar una discrepancia entre la regla anunciada y lo que realmente acepta el código. No apareció ninguna: con cadenas ASCII imprimibles, `matchesRegex` se comporta como se espera en los 1000 casos.

## Elías

`HotelServicePropertyTest` y `RoomServicePropertyTest`. En vez de elegir yo los datos, cada propiedad dice una regla que se tiene que cumplir siempre y jqwik genera 1000 entradas aleatorias buscando una que la rompa. Si la encuentra, la va reduciendo hasta el contraejemplo más simple.

Como jqwik es otro motor de la JUnit Platform, no se puede usar `MockitoExtension`: los mocks se crean a mano con `mock(...)` dentro de cada intento, y el `logout()` va en un `@AfterTry` en lugar de `@AfterEach`.

**Contraseñas de hotel (`HotelServicePropertyTest`)**

- `updatePassword_nuevaContrasena_seGuardaSiYSoloSiCumpleLaPolitica`: la nueva contraseña se guarda si y solo si cumple la política. Se cumple.
- `registerHotel_contrasena_seAceptaSiYSoloSiCumpleLaPolitica`: lo mismo al registrar un hotel. Falla: se aceptan contraseñas débiles (BUG-25).

Igual que Luis, el oráculo (`meetsPolicy`) está escrito a mano y no reutiliza la expresión regular del código. Para fiarme del propio oráculo, `oraculo_valoresFrontera_coincidenConLaPolitica` (un solo intento) comprueba que acepta `Abcdef1@` (8 caracteres) y rechaza `Abcde1@` (7) y la misma contraseña con un espacio al final. El generador no son cadenas al azar: usa un alfabeto con minúsculas, mayúsculas, dígitos, los símbolos válidos, espacios y símbolos que no cuentan (`!*`), con longitudes de 0 a 14. Con cadenas totalmente aleatorias casi ninguna sería válida y la mitad de la regla no se probaría.

**Habitaciones (`RoomServicePropertyTest`)**

- `addRoom_numeroYaExistente_siempreSeRechaza`: si el número ya existe en el hotel, se rechaza, sea cual sea (de 1 a 10.000). Falla, y jqwik reduce el contraejemplo a **128**, el primer valor fuera de la caché de `Integer` (BUG-27). Sin decirle que mirase ahí, encuentra justo la frontera.
- `addRoom_numeroYaExistenteEnCacheInteger_siempreSeRechaza`: la misma propiedad entre 1 y 127. Se cumple, lo que confirma que el fallo es la comparación con `==`.
- `addRoom_numeroNoRepetido_siempreSeAcepta`: un número que no está en el hotel siempre se acepta. Se cumple.
- Para `getAllAvailableRoomsByHotelId` se genera un escenario completo con `Combinators.combine`: qué habitaciones están disponibles, una lista de reservas (habitación, día de entrada y noches) y las fechas pedidas. El resultado se compara con un oráculo que calcula las habitaciones libres con intervalos [entrada, salida). De ahí salen dos propiedades:
  - *Seguridad*, `getAllAvailableRooms_nuncaDevuelveHabitacionNoDisponibleNiSolapada`: nunca devuelve una habitación ocupada o no disponible. Falla: por ejemplo, devuelve `[100, 101, 102]` cuando solo están libres `[101, 102]` (BUG-29), o salta `ConcurrentModificationException` (BUG-28).
  - *Completitud*, `getAllAvailableRooms_devuelveTodaHabitacionLibre`: devuelve todas las habitaciones libres. Falla por BUG-30 y BUG-28.
  - Como control, `getAllAvailableRooms_sinReservas_devuelveExactamenteLasDisponibles`: sin reservas pendientes devuelve justo las habitaciones disponibles. Se cumple, así que los fallos de arriba vienen del tratamiento de las reservas y no del filtro de disponibilidad.

En total son 9 propiedades: las 4 que fallan llevan `@Tag("bug")` y en `mvn test` se ejecutan las 5 que se cumplen.

## Martín

Test: `property/ReservationOverlapPropertyTest`, sobre `ReservationServiceImpl.createReservation` (con mocks, igual que los tests de unidad).

La idea era no probar unos cuantos pares de fechas escogidos a mano, sino comprobar la propiedad entera: **una reserva nueva se rechaza si y solo si se solapa con la que ya existe**.

- **Generador** (`@Provide stays()`): estancias `[entrada, salida)` que empiezan entre el día 1 y el 40 desde hoy y duran de 1 a 15 noches. Los rangos son pequeños a propósito, para que salgan a menudo pares que se solapan, que son contiguos o que tienen el mismo día de entrada. Con rangos grandes casi todo salía disjunto.
- **Oráculo**: dos estancias `[a, b)` y `[c, d)` se solapan cuando `c < b` y `a < d`. Lo escribimos en el propio test (`Stay.overlaps`) sin copiar las comparaciones de `createReservation`. Si las copiásemos, el test daría por buenas las mismas comparaciones erróneas del código.
- Con `Statistics.collect` se ve la distribución de los casos generados. En la propiedad de "no se solapan", por ejemplo, salió 94 % disjuntas y 6 % contiguas.

Propiedades:

| Propiedad | Intentos | Resultado |
|---|---|---|
| Se rechaza si y solo si se solapan | 1000 | falla (#5) |
| Si no se solapan, nunca se rechaza | 1000 | pasa |
| Si se solapan, siempre se rechaza | 1000 | falla (#5) |
| Mismo día de entrada, siempre se rechaza | 500 | pasa |
| Habitación sin reservas, nunca se rechaza | 200 | pasa |

Separar la propiedad en dos mitades ayudó a localizar el fallo: el código no rechaza de más, pero sí acepta reservas que se solapan. Las que pasan son precisamente las del mismo día de entrada, que es lo único que el código compara bien.

Cuando una propiedad falla, jqwik reduce el contraejemplo (*shrinking*). El contraejemplo mínimo depende de la semilla. En una ejecución salió existente [2, 3) y nueva [1, 3); en otra, existente [1, 3) y nueva [2, 3). En los dos casos son dos estancias que comparten una noche y no empiezan el mismo día.

Resultado: 3 propiedades en verde y 2 `bug`.

## Bugs encontrados

- Martín: #5 (solapamiento de reservas). Ya lo había encontrado el test de unidad, pero jqwik da un contraejemplo mínimo y deja claro que el fallo no es un caso suelto.

## Limitaciones

- Martín: solo se genera una reserva existente por habitación. Con varias reservas el oráculo sería el mismo, pero no lo llegamos a probar.
