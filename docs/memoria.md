# Memoria de la práctica de VVS: StayWell

Grupo: Luis Bereciartu, Elías Lameiro y Martín García.

El sistema que probamos es StayWell, una API REST de reservas de hotel hecha con Spring Boot 3, JPA y Spring Security con JWT, a partir del repositorio [Hotel-Booking-System-Rest-API](https://github.com/shivendra0852/Hotel-Booking-System-Rest-API). Al empezar quitamos todos los tests que traía y escribimos los nuestros desde cero. No hemos tocado el código de la aplicación (`src/main`): cuando un test encuentra un fallo, se documenta, pero no se arregla.

## Reparto

Nos repartimos el trabajo por clases de la aplicación y, además, cada uno se encargó de alguna herramienta concreta:

| | Clases | Herramientas propias |
|---|---|---|
| **Luis** | `CustomerServiceImpl`, `AdminServiceImpl`, `CustomDetailsService`, repositorios | ArchUnit, CheckStyle, SpotBugs |
| **Elías** | `HotelServiceImpl`, `RoomServiceImpl` | JETM (rendimiento) |
| **Martín** | `ReservationServiceImpl`, controladores, filtros JWT | JaCoCo, PiTest |

JUnit con Mockito, jqwik y las pruebas de integración los usamos los tres, cada uno sobre sus clases. Por eso esos documentos tienen una sección por persona.

Cada uno trabajó en su rama y lo integró en `main` con un pull request que revisaba otro compañero.

## Herramientas

| Herramienta | Nivel | Tipo | Documento |
|---|---|---|---|
| JUnit 5 + Mockito | Unidad | Dinámica, caja negra, funcional | [junit-mockito.md](junit-mockito.md) |
| jqwik | Unidad | Dinámica, caja negra, funcional (datos aleatorios) | [jqwik.md](jqwik.md) |
| `@DataJpaTest`, servicios con H2, `@WebMvcTest` | Integración | Dinámica, caja negra, funcional | [integracion.md](integracion.md) |
| ArchUnit | Integración | Dinámica, caja blanca, estructural | [archunit.md](archunit.md) |
| SpotBugs | Unidad | Estática, caja blanca, funcional | [spotbugs.md](spotbugs.md) |
| CheckStyle | Unidad | Estática, caja blanca, no funcional | [checkstyle.md](checkstyle.md) |
| JETM | Sistema | Dinámica, caja blanca, no funcional (rendimiento) | [jetm.md](jetm.md) |
| JaCoCo | | Calidad de las pruebas: cobertura | [jacoco.md](jacoco.md) |
| PiTest | | Calidad de las pruebas: mutación | [pitest.md](pitest.md) |

Cómo diseñamos los casos, en general:
- **Particiones de equivalencia y valores límite** en cada método, documentadas en el Javadoc de cada clase de test (por ejemplo: contraseña de 7 y 8 caracteres, número de habitación 127 y 128, check-in ayer, hoy y mañana).
- Estructura **Arrange / Act / Assert**, con **un solo assert** por test y nombres `metodo_condicion_resultadoEsperado`.
- Los tests que destapan un fallo comprueban el comportamiento **correcto**, así que fallan mientras el fallo exista. Llevan `@Tag("bug")` (o `@ArchTag("bug")`) para que el build normal siga en verde.

## Bugs encontrados

Hemos encontrado **40 defectos**. Cada uno tiene su fila en [BUGS.md](../BUGS.md) y su issue en GitHub (el ID coincide con el número: BUG-05 es la #5). Cada issue la abrió quien encontró el fallo, y el commit que añade el test la referencia.

| Herramienta con la que salió | Bugs |
|---|---|
| JUnit 5 + Mockito | #2, #5, #6, #8 a #11, #21 a #26, #28, #30, #32 a #35 |
| `@WebMvcTest` | #7, #12 a #20 |
| jqwik (confirma y reduce el contraejemplo) | #5, #25, #27, #28, #29, #30 |
| Integración con H2 | #27, #29, #47 |
| ArchUnit | #1, #3 |
| SpotBugs | #4, #37 (y confirma #27 y #31) |
| CheckStyle | #39 |
| JETM | #36 |
| Tests de los filtros JWT, a raíz de un hueco de JaCoCo | #38 |

Por persona: Luis 5, Elías 17 y Martín 18.

Los más serios, a nuestro juicio, son los de seguridad:
- cualquiera puede registrarse como administrador sin login (#20);
- varias reglas de `AppConfig` no se aplican nunca, así que un cliente puede modificar hoteles y habitaciones, y un hotel puede reservar (#13, #14, #15);
- el login devuelve el hash de la contraseña (#17);
- un cliente puede cancelar reservas de otro (#11).

También es grave que la aplicación acepte reservas que se solapan (#5), porque es la funcionalidad principal.

## Cobertura y mutación

Con todos los tests del build normal (396):

- **JaCoCo**: 576/576 líneas (100 %), 166/176 ramas (94,3 %) y 2737/2737 instrucciones (100 %), sobre servicios, controladores y configuración. Las ramas que faltan no se pueden alcanzar (salvo una que solo recorre un test `bug`) y se justifican en [jacoco.md](jacoco.md).
- **PiTest**: 220 mutantes. En la primera pasada murieron 189 (86 %); después de añadir los tests derivados de los supervivientes, 207 (94 %), con una *test strength* del 94 %. Los que quedan son, sobre todo, equivalentes; están explicados uno a uno en [pitest.md](pitest.md).

| | Tests |
|---|---|
| Build normal (`mvn clean test`) | 396, todos en verde |
| `@Tag("bug")` | 106, fallan todos (cada uno por un bug documentado) |
| `@Tag("performance")` (JETM) | 18 |

## Cómo ejecutar las pruebas

Todo desde la carpeta `StayWell/`. No hace falta MySQL: los tests usan H2 en memoria (perfil `test`).

| Qué | Comando |
|---|---|
| Tests y cobertura | `mvn clean test` (informe en `target/site/jacoco/index.html`) |
| Solo los tests de bugs | `mvn test -Dgroups=bug -DexcludedTestGroups=none` |
| Rendimiento (JETM) | `mvn test -Dgroups=performance -DexcludedTestGroups=bug` (resultados en `target/jetm/`) |
| Mutación | `mvn test-compile org.pitest:pitest-maven:mutationCoverage` (informe en `target/pit-reports/`) |
| CheckStyle | `mvn checkstyle:check` (reglas en `checkstyle-staywell.xml`) |
| SpotBugs | `mvn compile spotbugs:check`, o `mvn spotbugs:gui` para verlo |
| Una sola clase con `@Nested` | `mvn test "-Dtest=ReservationServiceImplTest*"` (sin el `*` no encuentra las clases anidadas) |

Si la ruta del proyecto tiene tildes o "ñ", PiTest no ejecuta ningún test; ver la nota en `pitest.md`.

## Limitaciones

- Las pruebas con base de datos usan H2 en modo MySQL, no un MySQL real. Comprobamos que las consultas propias (incluida `CURDATE()`) funcionan en H2, pero no es exactamente el entorno de producción, y los tiempos de JETM tampoco lo son.
- No hay una prueba de punta a punta que levante la aplicación entera (HTTP, servicio y base de datos a la vez). La cubrimos por partes: controladores con el servicio simulado y servicios con la base de datos real.
- Las propiedades de jqwik usan datos aleatorios, así que el contraejemplo reducido puede cambiar de una ejecución a otra.
- Hay 2 mutantes de `AppConfig` que no hemos conseguido matar ni explicar del todo (ver `pitest.md`).
- De seguridad solo hemos probado los permisos por rol y los filtros JWT. Hay cosas que vimos leyendo el código y no tienen test: la contraseña de MySQL está en claro en `application.properties` (lo comenta Luis en `checkstyle.md`) y la clave para firmar los JWT está escrita en `SecurityConstants`.
