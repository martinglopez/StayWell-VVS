# Pruebas basadas en propiedades con jqwik

## Clasificación

## Luis

`CustomerPasswordPropertyTest`: comprueba que `registerCustomer` acepta una contraseña **si y solo si** cumple la política anunciada (longitud ≥ 8, al menos una mayúscula, una minúscula, un dígito, un símbolo de `@#$%^&+=` y sin espacios en blanco). Se genera una cadena ASCII imprimible aleatoria con `Arbitraries.strings().withCharRange(32, 126)` (1000 ejecuciones por defecto).

El punto importante del diseño: el oráculo que decide si la contraseña "debería" ser válida **no reutiliza el regex de `CustomerServiceImpl.matchesRegex`**, sino que se reimplementa a mano con `Character.isUpperCase`, `Character.isLowerCase`, etc. Si se hubiera reutilizado el mismo regex para generar la entrada y para comprobar la salida, un fallo en ese regex habría pasado desapercibido (el test habría estado de acuerdo consigo mismo). Con el oráculo independiente, el test sí sería capaz de detectar una discrepancia entre la regla anunciada y lo que realmente acepta el código. No apareció ninguna: con cadenas ASCII imprimibles, `matchesRegex` se comporta como se espera en los 1000 casos.

## Elías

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
