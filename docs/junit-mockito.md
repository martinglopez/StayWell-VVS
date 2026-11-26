# Pruebas de unidad con JUnit 5 y Mockito

## Clasificación

## Luis

Clases: `CustomerServiceImpl`, `AdminServiceImpl`, `CustomDetailsService`. Mocks de Mockito para `CustomerDao`, `HotelDao`, `AdminDao`, `DeleteReasonDao` y `PasswordEncoder`; el usuario autenticado se simula con `SecurityTestUtils` (lo monta en `SecurityContextHolder`, que es lo que leen los `getCurrentLoggedIn*`).

Particiones de equivalencia y valores frontera por método (resumen; el detalle está en el Javadoc de cada clase de test):

- `registerCustomer`: email ya registrado como `Customer` | ya registrado como `Hotel` | contraseña de 7 caracteres (frontera inválida) | de 8 (frontera válida) | sin símbolo especial | con espacio en blanco | caso feliz (se guarda codificada, se devuelve el email).
- `updateName` / `updatePhone` / `updatePassword`: credenciales incorrectas | credenciales correctas con dato nuevo inválido (solo en `updatePassword`) | caso feliz (efecto en el DAO y mensaje de confirmación, en tests separados para que cada uno compruebe un solo aspecto).
- `deleteCustomer`: contraseña incorrecta | reserva con checkout = hoy (frontera, bloquea) | checkout = mañana (bloquea) | checkout = ayer (frontera, permite) | sin reservas (permite).
- `getToBeDeletedCustomers`: lista vacía (lanza excepción) | lista no vacía.
- `viewProfile`: cliente existe (devuelve perfil) | cliente autenticado no existe en BD (BUG-02).
- `registerAdmin`: email duplicado | caso feliz (contraseña codificada, rol asignado, valor de retorno).
- `CustomDetailsService.loadUserByUsername`: 4 particiones según qué `Optional` está presente (solo `Customer`, solo `Admin`, solo `Hotel`, ninguno).

38 tests en verde (29 + 4 + 5), 1 etiquetado `bug` (BUG-02). `mvn clean test -Dtest=CustomerServiceImplTest,AdminServiceImplTest,CustomDetailsServiceTest` desde `StayWell/`.

## Elías

## Martín

## Bugs encontrados

## Limitaciones
