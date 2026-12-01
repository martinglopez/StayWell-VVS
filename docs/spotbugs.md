# SpotBugs

> Responsable: Luis

## Clasificación

Estática (analiza el bytecode compilado, sin ejecutarlo) y de caja blanca. A diferencia de CheckStyle, no busca estilo sino **patrones de bug conocidos** (comparaciones incorrectas, posibles `NullPointerException`, mal uso de la API...), así que se clasifica como funcional.

## Qué se probó

`mvn compile spotbugs:spotbugs` sobre todo `src/main/java/com/staywell` (sin exclusiones; el `pom.xml` lo deja con `failOnError=false`, así que informa pero no rompe el build). Informe completo en `target/spotbugsXml.xml`.

## Diseño de los casos

Igual que con ArchUnit y CheckStyle, no hay "casos" que diseñar: SpotBugs aplica sus más de 400 detectores por defecto a todas las clases compiladas. El trabajo de diseño está en **clasificar cada aviso** (falso positivo esperado / real pero de otro dominio / real y mío) y, para los reales de mi bloque, escribir el test que lo confirme como comportamiento incorrecto.

## Resultados

121 avisos en total:

| Tipo | Nº | Clasificación |
|---|---|---|
| `EI_EXPOSE_REP2` | 86 | Falso positivo esperado |
| `EI_EXPOSE_REP` | 29 | Falso positivo esperado |
| `RC_REF_COMPARISON` | 2 | Real, dominio de Elías |
| `DM_DEFAULT_ENCODING` | 2 | Real, impacto bajo |
| `NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE` | 1 | **Real → BUG-04** |
| `DM_BOXED_PRIMITIVE_FOR_PARSING` | 1 | Real, impacto bajo, dominio de Elías |

Detalle:

- **`EI_EXPOSE_REP` / `EI_EXPOSE_REP2` (115 avisos, 95 % del total).** Los getters/builders de Lombok en las entidades JPA (`Hotel`, `Reservation`, `Customer`, `Room`...) y los constructores `@AllArgsConstructor` de los `*ServiceImpl` devuelven o almacenan referencias directas a objetos y colecciones mutables. Es el patrón estándar de una entidad JPA con Lombok y de inyección de dependencias por constructor; "corregirlo" implicaría copias defensivas en cada getter/constructor, fuera de la regla de no tocar `src/main`.
- **`RC_REF_COMPARISON` (2 avisos) → `RoomServiceImpl`.** Compara `Integer`/`Long` con `==` en vez de `.equals(...)`. Confirma de forma independiente los bugs de Elías sobre el número de habitación fuera de la caché de `Integer` (> 127).
- **`DM_BOXED_PRIMITIVE_FOR_PARSING` → `RoomServiceImpl.updatePrice`.** Usa un envoltorio para parsear en vez del método estático primitivo. Ineficiencia, no un fallo de comportamiento.
- **`NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE` → `GlobalExceptionHandler.myInvalidDataExpHandler` (línea 20).** Puede lanzar `NullPointerException` si `getFieldError()` devuelve `null` (error de validación a nivel de objeto, no de campo). Reproducido con `GlobalExceptionHandlerTest` (`@Tag("bug")`): se construye una `MethodArgumentNotValidException` real (no un mock, porque Mockito no puede mockearla de forma fiable) con un `BindingResult` cuyo `getFieldError()` devuelve `null`, y se comprueba que el manejador no debería lanzar `NullPointerException`.
- **`DM_DEFAULT_ENCODING` (2 avisos) → `JwtTokenGeneratorFilter` / `JwtTokenValidatorFilter`.** Usan `.getBytes()` sin especificar `UTF-8` al construir la clave HMAC. La clave es una constante ASCII fija, así que en la práctica no cambia de valor entre plataformas, pero depende implícitamente del `file.encoding` de la JVM.

## Bugs encontrados

- **BUG-04**: `GlobalExceptionHandler.myInvalidDataExpHandler` lanza `NullPointerException` con errores de validación a nivel de clase.
- Los `RC_REF_COMPARISON` y `DM_BOXED_PRIMITIVE_FOR_PARSING` son de `RoomServiceImpl`, dominio de Elías: se los confirmo a él para que los referencie en su documentación (ya tiene sus propios tests que lo demuestran).

## Limitaciones

- No hay en SpotBugs un detector equivalente a un CPD de código duplicado; la duplicación del método `matchesRegex` entre `CustomerServiceImpl` y `HotelServiceImpl` se detectó por revisión manual, no con esta herramienta.
- `DM_DEFAULT_ENCODING` no se ha convertido en un test de comportamiento: no falla en ningún entorno con el `file.encoding` por defecto de Linux/CI, así que no hay forma sencilla de demostrarlo con un assert.
- No se ha ejecutado `spotbugs:gui` para capturar pantallazos (quedaría bien en la memoria, pero no se ha priorizado frente a cerrar los huecos de la rúbrica).
