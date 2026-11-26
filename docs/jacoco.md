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

Medición final, con los tests de los tres, en `main`: 392 tests.

| Clase | Líneas | Ramas | Instrucciones |
|---|---|---|---|
| `service.impl.CustomerServiceImpl` | 95/95 | 28/28 | 100 % |
| `service.impl.AdminServiceImpl` | 8/8 | 2/2 | 100 % |
| `service.CustomDetailsService` | 21/21 | 10/10 | 100 % |
| `service.impl.HotelServiceImpl` | 102/102 | 30/30 | 100 % |
| `service.impl.RoomServiceImpl` | 122/122 | 43/52 | 566/576 |
| `service.impl.ReservationServiceImpl` | 96/96 | 27/32 | 100 % |
| `controller.*` (7 clases) | 63/64 | 2/4 | 403/409 |
| `config.JwtTokenValidatorFilter` | 19/19 | 8/8 | 100 % |
| `config.JwtTokenGeneratorFilter` | 24/24 | 10/10 | 100 % |
| `config.AppConfig` | 25/25 | sin ramas | 100 % |
| **Total** | **575/576 (99,8 %)** | **160/176 (90,9 %)** | **2721/2737 (99,4 %)** |

En líneas estamos prácticamente al 100 %. Lo que queda está en las ramas, y lo explicamos abajo.

## Por qué no llega al 100 %

- **`ReservationServiceImpl`, 5 ramas (líneas 59-60).** El código repite cada comparación a los dos lados del `||`: `checkIn.isEqual(r.getCheckinDate()) || checkIn.isEqual(r.getCheckinDate())`. Si la primera mitad es falsa, la segunda, que es idéntica, también lo es, así que su rama "verdadera" no se puede alcanzar. Lo mismo pasa con `checkOut`, que encima tiene el mismo valor que `checkIn`. Son ramas imposibles por el propio defecto (BUG-05, #5).
- **`LogoutController`, 1 línea y 2 ramas.** Es el `if (auth == null || !auth.isAuthenticated())`. Por HTTP no se puede llegar: todas las rutas de logout piden estar autenticado, así que una petición sin login se corta con 401 antes de llegar al controlador. Es código muerto.
- **`RoomServiceImpl`, 9 ramas (Elías).** <!-- Elías: explicar aquí por qué no se cubren -->

## Bugs encontrados

JaCoCo no encuentra bugs por sí mismo, pero los huecos de cobertura nos llevaron a uno: BUG-38 (#38), en los filtros JWT. Las ramas imposibles de `ReservationServiceImpl` son además un síntoma de BUG-05.

## Limitaciones

- Una cobertura alta no quiere decir que los tests sean buenos. Los controladores estaban al 100 % de líneas y aun así PiTest encontró 12 mutantes que no detectábamos (ver `pitest.md`).
- Las propiedades de jqwik generan datos aleatorios, así que alguna rama de las clases que prueban puede quedar cubierta en una ejecución y no en otra.
