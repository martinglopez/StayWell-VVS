# CheckStyle

> Responsable: Luis

## Clasificación

Estática (analiza el código fuente, sin ejecutarlo) y de caja blanca (mira la estructura interna: imports, indentación, patrones de código). No funcional en su configuración por defecto (estilo), aunque con reglas propias puede acercarse a detectar defectos funcionales.

## Qué se probó

Dos pasadas sobre todo `src/main/java/com/staywell`, con dos configuraciones distintas del plugin (`<configLocation>` en `pom.xml`):

1. **`google_checks.xml`** (la que trae el plugin de fábrica): primera pasada, solo para tener una referencia.
2. **`checkstyle-staywell.xml`** (fichero propio, en `StayWell/`): pensada para buscar patrones de defecto real, no estilo. Reglas incluidas y por qué:
   - `RegexpSinglelineJava` con el patrón `System\.out\.print`: para encontrar trazas de depuración olvidadas.
   - `StringLiteralEquality`: comparar cadenas con `==` en vez de `.equals(...)`.
   - `EqualsAvoidNull`: llamar a `x.equals("literal")` en vez de `"literal".equals(x)`, que puede lanzar `NullPointerException` si `x` es `null`.
   - `IllegalCatch`: capturar `Exception`/`Throwable` en vez del tipo concreto, que esconde el fallo real.
   - `MagicNumber`: números sin nombre metidos directamente en la lógica.
   - `CyclomaticComplexity` (máximo 10): métodos con demasiadas ramas, difíciles de probar y de razonar.
   - `HiddenField`, `MissingSwitchDefault`, `EmptyBlock`: otros patrones clásicos de defecto.

Cambiar `configLocation` en el `pom.xml` es un cambio en un fichero compartido por el equipo; se avisó por el grupo antes de subirlo.

## Diseño de los casos

No hay "casos de prueba" propios: CheckStyle recorre automáticamente todo el código fuente con las reglas activas. El diseño está en **qué reglas activar y con qué parámetros** (por ejemplo, `ignoreNumbers = -1, 0, 1, 2` en `MagicNumber`, para no llenar el informe de ruido con los números más triviales), de forma que el informe señale patrones con valor real y no solo estilo.

## Resultados

**Primera pasada (`google_checks.xml`)**: 2752 avisos, desglose por regla:

| Regla | Nº avisos |
|---|---|
| `FileTabCharacterCheck` | 1263 |
| `IndentationCheck` | 901 |
| `CustomImportOrderCheck` | 333 |
| `LineLengthCheck` | 109 |
| `MissingJavadocTypeCheck` | 65 |
| `WhitespaceAroundCheck` | 21 |
| `NeedBracesCheck` | 18 |
| `MissingJavadocMethodCheck` | 16 |
| `WhitespaceAfterCheck` | 12 |
| `MemberNameCheck` | 4 |
| `GenericWhitespaceCheck` | 3 |
| `VariableDeclarationUsageDistanceCheck` | 3 |
| `ParameterNameCheck` | 2 |
| `CommentsIndentationCheck` | 2 |

El 100 % son de estilo (el proyecto original usa tabuladores, no sigue el orden de imports de Google, no tiene Javadoc opcional, etc.). No revelan ningún defecto de comportamiento, así que no se ha tocado `src/main` para "arreglarlos".

**Segunda pasada (`checkstyle-staywell.xml`)**: 21 avisos, todos revisados a mano:

| Regla | Nº | Clasificación |
|---|---|---|
| `RegexpSinglelineJava` (System.out) | 6 | **3 hallazgos reales** (ver abajo) |
| `MagicNumber` | 6 | 1 real relevante (ver abajo), el resto son valores triviales (`8` como longitud mínima de contraseña, `30000000` como milisegundos de expiración del JWT) |
| `EqualsAvoidNull` | 6 | Estilo defensivo, sin impacto observado (ver limitaciones) |
| `CyclomaticComplexity` | 2 | Confirman la complejidad ya conocida de `ReservationServiceImpl.createReservation` (11) y `RoomServiceImpl.getAllAvailableRoomsByHotelId` (14), ambas con varios bugs ya documentados por Martín y Elías |
| `IllegalCatch` | 1 | 1 real relevante (ver abajo) |

## Bugs encontrados

- **`HotelServiceImpl.getHotelsNearMe`, líneas 155 y 157**: `System.out.println(111)` / `System.out.println(222)`, trazas de depuración en producción. Demostrado con `HotelServiceImplConsoleOutputTest.getHotelsNearMe_ejecucionCorrecta_noEscribeNadaEnLaSalidaEstandar` (`@Tag("bug")`). Issue abierta aparte de las 37 originales (su número lo da GitHub al crearla; ver fila "BUG-N" en `BUGS.md`).
- **`JwtTokenGeneratorFilter` (líneas 30 y 35) y `JwtTokenValidatorFilter` (líneas 39 y 50)**: las mismas trazas de depuración en los filtros JWT. No se ha escrito un test para esto (son clases de filtro, fuera de mi bloque), se lo paso a Martín porque además está mirando la cobertura de `JwtTokenValidatorFilter`.
- **Pista para Martín**: en `JwtTokenValidatorFilter` línea 37, el `MagicNumber` que salta es el número `7`, que corresponde a un `substring(7)`. Coincide con lo que ya tenía anotado en la memoria: si el generador no añade el prefijo `Bearer ` y el validador siempre recorta 7 caracteres, el validador puede estar cortando el propio token en vez del prefijo. No lo he confirmado con un test (es su bloque de la rúbrica, no el mío), solo dejo la pista.

## Limitaciones

- `IllegalCatch` y `EqualsAvoidNull` saltan solo en los filtros JWT (`config/`), que no están en mi reparto; no se ha escrito test para esos hallazgos, solo se documentan aquí para que quien toque esa clase los tenga en cuenta.
- `checkstyle-staywell.xml` no incluye reglas para código duplicado (no hay ningún check de CheckStyle equivalente a un CPD) ni para secretos en ficheros `.properties` — ver el hallazgo manual más abajo.
- No se ha medido si las reglas propias generan falsos positivos en código que no sea de producción (DTOs, tests); como `checkstyle:check` solo recorre `src/main/java` por defecto, no ha hecho falta excluir nada.

## Hallazgo manual (ninguna herramienta del toolkit lo detecta)

`src/main/resources/application.properties` tiene la contraseña de la base de datos MySQL en texto plano, en un fichero versionado. Ni CheckStyle ni SpotBugs analizan ficheros `.properties`, así que esto se confirmó leyendo el fichero a mano. No se ha abierto issue aparte (es un hallazgo de configuración, no de código, y cambiar `application.properties` sería tocar `src/main`); se deja documentado aquí.
