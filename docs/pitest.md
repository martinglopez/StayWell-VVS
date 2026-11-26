# Pruebas de mutación con PiTest

> Responsable: Martín (cada uno añade el párrafo de los mutantes de sus clases)

## Clasificación

Como JaCoCo, sirve para **evaluar la calidad de las pruebas**, no para probar el sistema directamente. Es dinámica y de caja blanca. Corresponde a la "mutación de código" de los apuntes: se altera el código simulando fallos comunes (cambiar una comparación, negar una condición, quitar una llamada, devolver `null`...) y se mira si los tests se dan cuenta.

Para cada mutante PiTest vuelve a ejecutar los tests que pasan por esa línea:
- si alguno falla, el mutante está **muerto** (bien: los tests detectan el cambio);
- si todos pasan, **sobrevive** (hay un cambio en el código que ningún test nota);
- si ningún test pasa por esa línea, queda **sin cobertura**.

La puntuación es muertos / generados. La *test strength* es lo mismo pero solo entre los mutantes que tienen cobertura.

## Configuración

En el `pom.xml` (plugin `pitest-maven` 1.19.1 con `pitest-junit5-plugin`):

- `targetClasses`: `com.staywell.service.*`, `com.staywell.controller.*` y `com.staywell.config.*`. Al principio solo estaba `service.impl.*` y lo ampliamos para que entraran los controladores y la seguridad.
- Fuera los grupos `bug` y `performance`. PiTest exige que todos los tests pasen antes de mutar, y los `bug` fallan a propósito.
- Fuera `architecture.*`. Las reglas de ArchUnit no comprueban comportamiento, así que no tiene sentido usarlas para matar mutantes.
- Mutadores por defecto: `NegateConditionals`, `ConditionalsBoundary`, `VoidMethodCall`, `NullReturnVals`, `EmptyObjectReturnVals`, `PrimitiveReturns`, `BooleanTrue/FalseReturns`, `Increments` y `Math`.

Se lanza con `mvn test-compile org.pitest:pitest-maven:mutationCoverage` desde `StayWell/`, y el informe queda en `target/pit-reports/`.

**Problema con la ruta:** si la carpeta del proyecto tiene caracteres no ASCII (a uno de nosotros le pasaba por la "ñ" de "4 año"), PiTest se ejecuta pero dice `Ran 0 tests` y todo sale sin cobertura. La solución que encontramos fue crear una unidad virtual con `subst V: "<carpeta>"` y lanzarlo desde `V:\...\StayWell`.

## Primera pasada

Con todos los tests de los tres ya en `main`, antes de añadir nada por PiTest:

| Clases | Mutantes muertos |
|---|---|
| Clases de Luis (`CustomerServiceImpl`, `AdminServiceImpl`, `CustomDetailsService`) | 45/45 |
| Clases de Elías (`HotelServiceImpl`, `RoomServiceImpl`) | 72/77 |
| `ReservationServiceImpl` | 29/32 |
| `controller.*` | **28/44 (64 %)**, con 12 supervivientes y 4 sin cobertura |
| `config.*` (filtros JWT y `AppConfig`) | 15/22 |
| **Total** | **189/220 (86 %)**, test strength 88 % |

Lo que más llama la atención son los controladores: estaban al 100 % de líneas en JaCoCo y aun así sobrevivía un tercio de los mutantes.

## Tests derivados de los mutantes

### Luis

No hizo falta añadir nada: en `CustomerServiceImpl`, `AdminServiceImpl` y `CustomDetailsService` murieron los 45 mutantes en la primera pasada. Los tests de unidad ya comprobaban los efectos (`verify` sobre los DAO, la contraseña codificada, el valor devuelto) y no solo que no se lanzase una excepción.

### Elías

<!-- Elías -->

### Martín

**Controladores.** Casi todos los supervivientes eran del tipo "replaced return value with null". Si el controlador devuelve `null` en vez del `ResponseEntity`, Spring responde 200 con el cuerpo vacío, y nuestros tests de esos endpoints solo miraban el código de estado, así que no lo notaban. Añadimos tests que comprueban también el **cuerpo** de la respuesta:
- `CustomerController`: `updatePassword`, `updatePhone`, `deleteCustomer` y la lista de cuentas a borrar.
- `HotelController`: `updatePassword` y `getHotelsInCity`.
- `ReservationController`: reservas del cliente y reserva por id.
- `RoomController`: `deleteRoom`.
- `LogoutController`: el mensaje de los endpoints de logout.

Los 4 sin cobertura de `LoginController` eran las lambdas de los `orElseThrow` ("Invalid Username or password"): no había ningún test de un login con un usuario que no está en la BD que comprobara el mensaje. Añadimos ese test.

**Filtros JWT.** Sobrevivía el mutante que hace que `populateAuthorities` devuelva `""`: comprobábamos que el token llevaba el usuario, pero no los roles. Añadimos `generar_loginConUsuarioAutenticado_elTokenLlevaLasAutoridades` en `JwtFiltersTest`.

## Resultado final y mutantes equivalentes

| Clases | Antes | Después |
|---|---|---|
| `controller.*` | 28/44 (64 %) | **42/44 (95 %)** |
| `config.JwtTokenGeneratorFilter` | 8/11 | 9/11 |
| `config.JwtTokenValidatorFilter` | 7/9 | 7/9 |
| `config.AppConfig` | 0/2 | 0/2 |
| `ReservationServiceImpl` | 29/32 | 29/32 |
| Clases de Luis | 45/45 | 45/45 |
| Clases de Elías | 72/77 | 72/77 |
| **Total** | **189/220 (86 %)**, strength 88 % | **204/220 (93 %)**, strength 94 % |

Los que quedan vivos en las clases de Martín, y por qué:

- **`ReservationServiceImpl`, 3 mutantes: "removed call to `setReservations`"** (líneas 106, 112 y 117 de `cancelReservation`). El código saca la lista con `getReservations()`, la modifica en el sitio con `remove()` y luego vuelve a poner **la misma** lista con `setReservations()`. Quitar esa llamada no cambia nada, así que son equivalentes.
- **Filtros JWT, 4 mutantes: "removed call to `println`".** Son trazas de depuración (`System.out.println(1)`, el nombre de usuario...). Quitarlas no cambia el comportamiento; equivalentes. Se podrían matar capturando `System.out`, pero sería comprobar que el código imprime basura, justo lo contrario de lo que queremos (el `println` de `HotelServiceImpl` es BUG-39).
- **`LogoutController`, "removed call to `SecurityContextLogoutHandler.logout`".** La aplicación es `STATELESS`: no hay sesión que invalidar y el contexto se crea de nuevo en cada petición, así que desde fuera no se nota. Equivalente.
- **`LogoutController`, 1 sin cobertura**: la rama de usuario no autenticado, que no se puede alcanzar por HTTP (ver `jacoco.md`).
- **`AppConfig`, 2 mutantes: devolver `null` en vez del `SecurityFilterChain` o del `PasswordEncoder`.** No conseguimos matarlos. Nuestra hipótesis es que los tests de controladores reutilizan el contexto de Spring que ya está en caché, y PiTest no llega a reconstruir esos beans con el mutante. No lo hemos confirmado.

## Limitaciones

- Una pasada completa tarda unos minutos, así que durante el desarrollo lo lanzábamos por clases (`-DtargetClasses=...`).
- Los tests `bug` no cuentan. Un mutante que solo detectaría un test `bug` aparece como superviviente; es lo que pasa con los `println` de `getHotelsNearMe`.
- Con los mutadores por defecto no se generan mutantes de cosas como cambiar el orden de las llamadas o devolver otra colección distinta de la vacía, así que el 93 % no quiere decir que los tests detecten "el 93 % de los errores".
