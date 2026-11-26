# Pruebas de rendimiento con JETM

> Responsable: Elías

## Clasificación

Prueba dinámica, de caja blanca y no funcional (rendimiento). Lo que se comprueba no es qué devuelve el servicio, sino cuánto tarda y cuántas consultas SQL lanza. Es caja blanca porque los escenarios se diseñaron mirando el código: qué bucles recorre cada método y qué relaciones carga Hibernate.

Se mide en dos niveles:

- **Unidad**: solo la lógica del servicio, con los DAO simulados con Mockito. Mide el coste del algoritmo, sin base de datos.
- **Integración** (lo más cercano a sistema que tenemos sin levantar el servidor): servicio real + Spring Data JPA + Hibernate + H2 en memoria.

## Qué se probó

Tres operaciones de mis clases, elegidas porque son las que dependen del tamaño de los datos:

| Operación | Por qué |
|---|---|
| `RoomServiceImpl.getAllAvailableRoomsByHotelId` | Recorre todas las reservas pendientes del hotel y, por cada una, todas sus habitaciones (doble bucle). |
| `RoomServiceImpl.addRoom` | Recorre las habitaciones del hotel para buscar un número repetido. |
| `HotelServiceImpl.getHotelsInCity` | Devuelve todos los hoteles de una ciudad, y cada `Hotel` arrastra sus relaciones. |

Cada una con **10, 100 y 1000** elementos (habitaciones con una reserva pendiente cada una, o hoteles).

Clases (en `com.staywell.performance`):

- `JetmSupport`: configura JETM y tiene el método `measure`, que hace el calentamiento, las iteraciones medidas y guarda el resultado en `target/jetm/jetm-results.csv`.
- `PerformanceRequirements`: los umbrales.
- `RoomServicePerformanceTest` y `HotelServicePerformanceTest`: nivel de unidad.
- `ServiceIntegrationPerformanceTest`: nivel de integración, más los dos tests que cuentan sentencias SQL.

## Diseño de los casos

El proyecto no tiene requisitos de rendimiento, así que los fijamos nosotros:

| Requisito | Nivel | Umbral |
|---|---|---|
| RNF-01 | Unidad | Media por llamada menor de 20 ms con hasta 1000 elementos |
| RNF-02 | Integración | Media por llamada menor de 250 ms con hasta 1000 elementos |
| RNF-03 | Integración | Como mucho 5 sentencias SQL por llamada, sea cual sea el número de elementos |

El RNF-03 lo añadí porque el tiempo depende de la máquina y el número de consultas no: es un criterio que da lo mismo en cualquier ordenador. Se cuenta con las estadísticas de Hibernate (`Statistics.getPrepareStatementCount()`).

Cómo se mide cada operación:

1. **Calentamiento sin medir** (50 vueltas en unidad, 5 en integración). Las primeras ejecuciones son más lentas porque Java está cargando clases, el JIT todavía no ha compilado el código y Hibernate prepara sus consultas.
2. **Iteraciones medidas** (200 en unidad, 30 en integración, que son más lentas). Cada una se mete en un `EtmPoint` de JETM (`createPoint` al empezar, `collect` al acabar) y JETM calcula la media, el mínimo y el máximo.
3. **La preparación queda fuera del cronómetro**: antes de cada iteración se crean los datos y, en integración, se hace `em.clear()` para que la operación lea de la base de datos como lo haría una petición nueva, y no de la caché de Hibernate.

En `getAllAvailableRoomsByHotelId` las reservas se ponen en fechas que no coinciden con las pedidas. Así el doble bucle se recorre entero y no salta la `ConcurrentModificationException` de BUG-28, que cortaría la medida.

Las pruebas llevan `@Tag("performance")` y el `pom.xml` las excluye del build normal. Se lanzan aparte, desde `StayWell/`:

```
mvn test -Dgroups=performance -DexcludedTestGroups=bug
```

Los dos tests que demuestran el N+1 llevan además `@Tag("bug")`, así que no entran en ese comando. Se lanzan con:

```
mvn test -Dgroups=bug -DexcludedTestGroups=none -Dtest=ServiceIntegrationPerformanceTest
```

## Resultados

18 tests de rendimiento en verde (3 + 6 + 9): todas las medias cumplen RNF-01 y RNF-02. Tiempos medios en milisegundos, de una ejecución en este repositorio (`target/jetm/jetm-results.csv`):

**Unidad (DAO simulados, 200 iteraciones)**

| Operación | n = 10 | n = 100 | n = 1000 |
|---|---|---|---|
| `getHotelsInCity` | 0,11 | 0,08 | 0,06 |
| `addRoom` | 0,28 | 0,13 | 0,19 |
| `getAllAvailableRoomsByHotelId` | 0,06 | 0,73 | 2,14 |

**Integración (servicio + Hibernate + H2, 30 iteraciones)**

| Operación | n = 10 | n = 100 | n = 1000 |
|---|---|---|---|
| `getHotelsInCity` | 2,06 | 7,12 | 58,35 |
| `getAllAvailableRoomsByHotelId` | 8,33 | 14,04 | 50,88 |
| `addRoom` | 25,81 | 40,59 | 71,06 |

**Cómo escala**

- En unidad todo está muy por debajo de 1 ms salvo `getAllAvailableRoomsByHotelId`, que crece con n por el doble bucle (de 0,06 a 2,14 ms). Aun así queda lejos de los 20 ms: la lógica en sí no es el problema.
- En integración los tiempos son entre 20 y 1000 veces mayores que en unidad. Casi todo el coste está en el acceso a datos.
- `getHotelsInCity` es la que peor escala: de 100 a 1000 hoteles el tiempo se multiplica por 8, casi lo mismo que los datos. Es lo que cabe esperar si cada hotel lanza sus propias consultas (ver BUG-36).

**Número de sentencias SQL (RNF-03)**

| Operación | n = 10 | n = 100 | Patrón |
|---|---|---|---|
| `getHotelsInCity` | 41 | 401 | 1 + 4 * N |
| `getAllAvailableRoomsByHotelId` | 15 | 105 | N + 5 |

Ninguna cumple el límite de 5 sentencias, y las dos crecen con N.

## Bugs encontrados

- **BUG-36** (#36): problema N+1 por relaciones `EAGER`. `Hotel` tiene cuatro colecciones con `FetchType.EAGER` (`amenities`, `rooms`, `reservations` y `feedbacks`), así que por cada hotel que devuelve la consulta Hibernate lanza cuatro consultas más: 1 + 4 * N. En `getAllAvailableRoomsByHotelId` pasa algo parecido con las reservas de cada habitación. Lo demuestran `getHotelsInCity_nHoteles_numeroDeSentenciasSqlAcotado` y `getAllAvailableRoomsByHotelId_nHabitaciones_numeroDeSentenciasSqlAcotado`, y es lo que explica el crecimiento lineal del tiempo en la tabla de integración.

## Limitaciones

- **H2 en vez de MySQL.** H2 en memoria es mucho más rápido que un MySQL real con red y disco, así que los tiempos absolutos de integración son optimistas. Por eso el umbral de RNF-02 deja bastante margen.
- **Máquina de desarrollo.** Los tiempos cambian entre ejecuciones y entre ordenadores; las tablas son de una ejecución concreta. Lo que sí es estable es el número de sentencias SQL.
- **Las pruebas se ejecutan aparte a propósito.** Al principio iban dentro de `mvn test` y, cuando la suite creció (más de 300 tests con los controladores), las medidas de integración salían hasta 8 veces más lentas por la memoria y el recolector de basura. Medir rendimiento mezclado con todo lo demás no era fiable.
- **El log de SQL falseaba las medidas.** `@DataJpaTest` activa `showSql` por defecto aunque `application-test.properties` diga lo contrario. Con el N+1 se escribían unas 178.000 líneas dentro del tiempo medido y `getHotelsInCity` con 1000 hoteles salía a unos 750 ms en lugar de unos 50. Se arregló con `@DataJpaTest(showSql = false)`.
- No se ha probado la concurrencia (varios usuarios a la vez) ni el rendimiento a través de HTTP; solo la capa de servicio.
