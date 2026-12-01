# ArchUnit

> Responsable: Luis

## Clasificación

Dinámica (las reglas se ejecutan como tests de JUnit, sobre las clases ya compiladas), de caja blanca (mira paquetes y dependencias internas) y estructural: no comprueba el resultado de ningún método, sino que el diseño respeta un conjunto de reglas arquitectónicas. Es una prueba de integración en el sentido de que las reglas atraviesan varias clases y paquetes a la vez.

## Qué se probó

Dos ficheros, `architecture/LayeredArchitectureTest` y `architecture/DesignRulesTest`, con reglas sobre todo el código de `com.staywell`:

- **Capas**: los controladores no pueden ser usados por nadie, los servicios solo por los controladores, y los repositorios solo por los servicios.
- **Nomenclatura de repositorios**: todo lo que vive en `com.staywell.repository` tiene que ser una interfaz y su nombre tiene que acabar en `Dao`.
- **Nomenclatura de implementaciones**: todo lo que vive en `com.staywell.service.impl` tiene que acabar en `Impl`.
- **Jerarquía de excepciones**: cualquier clase cuyo nombre acabe en `Exception` tiene que heredar de `RuntimeException` y vivir en el paquete `exception`.
- **Acceso directo controlador → repositorio**: ningún controlador puede depender de clases del paquete `repository` (una forma distinta de comprobar lo mismo que la regla de capas, pero con la API de dependencias en vez de la de capas).
- **Ciclos entre paquetes**: los paquetes de primer nivel (`controller`, `service`, `repository`, `dto`, `model`...) no pueden depender unos de otros formando un ciclo.

## Diseño de los casos

No hay "valores de entrada" como en un test unitario: cada regla es un escenario completo que ArchUnit evalúa sobre todas las clases compiladas. Lo que sí se diseñó con cuidado fue **qué aspectos estructurales distintos comprobar** (nomenclatura, capas, herencia, ciclos), para no repetir el mismo tipo de comprobación con otra sintaxis. Un detalle importante: `@AnalyzeClasses` por defecto analiza también las clases de test, así que en las dos clases hay que excluirlas explícitamente (`importOptions = ImportOption.DoNotIncludeTests.class`); si no, las propias clases `*Test`/`*DaoTest` violan la regla de nomenclatura de repositorios y la de implementaciones de servicio, porque ni son interfaces `*Dao` ni acaban en `Impl`. Lo descubrí la primera vez que lo ejecuté: sin ese filtro, 3 de las 5 reglas fallaban por culpa de mis propios tests, no del código de producción.

## Resultados

6 reglas en total (`mvn clean test` desde `StayWell/`):

| Regla | Resultado en build normal | ¿Por qué? |
|---|---|---|
| Capas (`LayeredArchitectureTest`) | Excluida del build normal (`@ArchTag("bug")`) | Falla por BUG-01 |
| Controlador → repositorio | Excluida del build normal (`@ArchTag("bug")`) | Falla por BUG-01 (visto desde otro ángulo) |
| Repositorios `*Dao` e interfaz | Pasa | — |
| Implementaciones `*Impl` | Pasa | — |
| Excepciones heredan de `RuntimeException` | Pasa | — |
| Sin ciclos entre paquetes | Excluida del build normal (`@ArchTag("bug")`) | Falla por BUG-03 |

Para comprobar que las tres reglas etiquetadas `bug` fallan de verdad (y no que alguien las dejó vacías): `mvn test -Dgroups=bug -DexcludedTestGroups=none` desde `StayWell/` — las 3 fallan.

## Bugs encontrados

- **BUG-01**: `LoginController` accede directamente a `AdminDao`, `CustomerDao` y `HotelDao`, saltándose la capa de servicios. Detectado dos veces, por dos reglas distintas (capas y dependencia directa), lo que confirma que no es un falso positivo de una regla concreta.
- **BUG-03**: ciclo de dependencias entre los paquetes `dto` y `model` (varios DTOs usan `model.Address`, y `model.Reservation` usa `dto.Payment` como campo `@Embeddable`).

## Limitaciones

- ArchUnit no "arregla" nada ni sugiere cómo romper el ciclo o la dependencia; solo confirma que existen. La forma de romper el ciclo (por ejemplo, moviendo `Address` a su propio paquete) no se ha explorado porque implicaría tocar `src/main`.
- La regla de "sin ciclos" compara paquetes de primer nivel (`dto`, `model`, `service`...), no subpaquetes; un ciclo solo entre `dto.request` y `dto.response`, por ejemplo, no lo detectaría esta regla concreta.
- No se comprobó ninguna regla sobre anotaciones (por ejemplo, "todo `@Service` debe implementar una interfaz de `com.staywell.service`"); se podría añadir, pero no se consideró prioritario frente a los huecos de la rúbrica.
