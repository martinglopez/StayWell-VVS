# Cobertura con JaCoCo

> Responsable: Martín

## Clasificación

JaCoCo no es una técnica de prueba sino una forma de **medir la calidad de las pruebas** que ya tenemos. Es dinámica (necesita ejecutar los tests) y de caja blanca (mira qué partes del código se han ejecutado). Dice qué código se ha ejecutado, pero no si los tests comprueban algo útil; para eso está PiTest (`pitest.md`).

## Qué se probó

JaCoCo instrumenta el bytecode al lanzar `mvn clean test` y deja el informe en `StayWell/target/site/jacoco/index.html`. Da varias métricas; usamos estas tres:

- **instrucciones**: instrucciones de bytecode ejecutadas. Es lo más parecido a la cobertura de sentencias.
- **ramas**: cada salto condicional del bytecode, por su lado verdadero y por el falso. Un `a || b` cuenta como dos decisiones, así que se acerca a la cobertura de condiciones de los apuntes.
- **líneas**: una línea cuenta como cubierta si se ejecuta alguna de sus instrucciones.

En el `pom.xml` quitamos de la medición `dto`, `model`, `enums`, `exception` y `StayWellApplication`. Son clases sin lógica: getters y setters de Lombok, enums y las excepciones. Contarlas subiría el porcentaje sin decir nada. Hay un efecto secundario: `GlobalExceptionHandler` está en el paquete `exception` y tampoco se mide, aunque sí tiene tests (`GlobalExceptionHandlerTest` y, indirectamente, los de controladores).

Los tests `@Tag("bug")` y `performance` no se ejecutan en el build normal, así que no cuentan para la cobertura.

## Diseño de los casos

No se diseñan casos para JaCoCo, pero lo usamos para buscar huecos: si una línea o rama salía sin cubrir, mirábamos si faltaba un caso de prueba o si era imposible llegar a ella.

El caso más claro fue `JwtTokenValidatorFilter`: en la primera medición tenía **7 de 19 líneas**, porque nadie probaba el filtro directamente (los tests de controladores usan `@WithMockUser`, que no pasa por el token). Escribimos `JwtFiltersTest` y quedó en 19/19 líneas y 8/8 ramas. Además, al probarlo salió un bug nuevo, BUG-38 (#38).

## Resultados

Medición final, con los tests de los tres, en `main`: 396 tests.

| Clase | Líneas | Ramas | Instrucciones |
|---|---|---|---|
| `service.impl.CustomerServiceImpl` | 95/95 | 28/28 | 100 % |
| `service.impl.AdminServiceImpl` | 8/8 | 2/2 | 100 % |
| `service.CustomDetailsService` | 21/21 | 10/10 | 100 % |
| `service.impl.HotelServiceImpl` | 102/102 | 30/30 | 100 % |
| `service.impl.RoomServiceImpl` | 122/122 | 47/52 | 100 % |
| `service.impl.ReservationServiceImpl` | 96/96 | 27/32 | 100 % |
| `controller.*` (7 clases) | 64/64 | 4/4 | 100 % |
| `config.JwtTokenValidatorFilter` | 19/19 | 8/8 | 100 % |
| `config.JwtTokenGeneratorFilter` | 24/24 | 10/10 | 100 % |
| `config.AppConfig` | 25/25 | sin ramas | 100 % |
| **Total** | **576/576 (100 %)** | **166/176 (94,3 %)** | **2737/2737 (100 %)** |

Líneas e instrucciones llegan al 100 %. Lo que queda son 10 ramas, y las explicamos abajo.

## Por qué no llega al 100 %

- **`ReservationServiceImpl`, 5 ramas (líneas 59-60).** El código repite cada comparación a los dos lados del `||`: `checkIn.isEqual(r.getCheckinDate()) || checkIn.isEqual(r.getCheckinDate())`. Si la primera mitad es falsa, la segunda, que es idéntica, también lo es, así que su rama "verdadera" no se puede alcanzar. Lo mismo pasa con `checkOut`, que encima tiene el mismo valor que `checkIn`. Son ramas imposibles por el propio defecto (BUG-05, #5).
- **`LogoutController` (ya cubierto).** Durante un tiempo tuvo 1 línea y 2 ramas sin cubrir: el `if (auth == null || !auth.isAuthenticated())`. Lo habíamos dado por código muerto, porque por HTTP no se llega (todas las rutas de logout piden estar autenticado y la seguridad corta antes con 401). Al ver que Elías había cubierto unas condiciones de `RoomServiceImpl` que también creíamos imposibles, lo volvimos a mirar: como unidad, el método sí se puede llamar con `auth = null` o con un token sin autenticar. Lo hicimos en `LogoutControllerUnitTest` (3 tests) y quedó en 8/8 líneas y 4/4 ramas.
- **`RoomServiceImpl`, 5 ramas (Elías).** En la primera medición salían 43/52 ramas y 566/576 instrucciones. Faltaba un caso, una reserva que termina antes de las fechas pedidas, y por eso nadie ejecutaba los `isBefore` de las líneas 195 y 196. Lo encontró PiTest (ver `pitest.md`) y, con el test añadido, quedan 47/52 ramas y 576/576 instrucciones. Sospechábamos que la diferencia venía de jqwik, pero no: lancé `mvn clean test` tres veces y también `RoomServiceImplTest` solo, y siempre salen las mismas 47/52. Las 5 ramas que faltan están en la condición de `getAllAvailableRoomsByHotelId` (líneas 193-196):
  - **4 no se pueden cubrir.** En las líneas 193 y 194 cada comparación se repite a los dos lados del `||` (`checkIn.isEqual(r.getCheckinDate()) || checkIn.isEqual(r.getCheckinDate())`): si la primera es falsa, la segunda, que es idéntica, también, así que su lado verdadero no se alcanza nunca. En las líneas 195 y 196, `isAfter(x) && isBefore(x)` con la misma fecha `x` nunca es cierto. Es el mismo patrón que en `ReservationServiceImpl` y son síntoma de BUG-29 (#29).
  - **1 solo la cubre un test `bug`.** Es el lado verdadero de `checkOut.isEqual(r.getCheckinDate())` en la línea 194: que el día de salida pedido coincida con el de entrada de una reserva. El único test que lo recorre es el de BUG-30 (#30), que lleva `@Tag("bug")` y no cuenta en la cobertura. Cualquier otro test que pase por ahí falla, porque por la precedencia de `&&` y `||` se quita una habitación que está libre. Si se mide `RoomServiceImplTest` con los tests `bug`, salen 48/52, y las 4 que faltan son las imposibles.

## Bugs encontrados

JaCoCo no encuentra bugs por sí mismo, pero los huecos de cobertura nos llevaron a uno: BUG-38 (#38), en los filtros JWT. Las ramas imposibles de `ReservationServiceImpl` son además un síntoma de BUG-05.

## Limitaciones

- Una cobertura alta no quiere decir que los tests sean buenos. Los controladores tenían 63 de 64 líneas cubiertas (la que faltaba era la de `LogoutController`) y aun así PiTest encontró 12 mutantes que no detectábamos (ver `pitest.md`).
- Hay ramas que solo recorre un test `bug`, y esos tests no cuentan en la medición. Pasa con una rama de `RoomServiceImpl` (ver arriba).
