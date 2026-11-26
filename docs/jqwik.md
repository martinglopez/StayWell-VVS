# Pruebas basadas en propiedades con jqwik

## Clasificación

## Luis

`CustomerPasswordPropertyTest`: comprueba que `registerCustomer` acepta una contraseña **si y solo si** cumple la política anunciada (longitud ≥ 8, al menos una mayúscula, una minúscula, un dígito, un símbolo de `@#$%^&+=` y sin espacios en blanco). Se genera una cadena ASCII imprimible aleatoria con `Arbitraries.strings().withCharRange(32, 126)` (1000 ejecuciones por defecto).

El punto importante del diseño: el oráculo que decide si la contraseña "debería" ser válida **no reutiliza el regex de `CustomerServiceImpl.matchesRegex`**, sino que se reimplementa a mano con `Character.isUpperCase`, `Character.isLowerCase`, etc. Si se hubiera reutilizado el mismo regex para generar la entrada y para comprobar la salida, un fallo en ese regex habría pasado desapercibido (el test habría estado de acuerdo consigo mismo). Con el oráculo independiente, el test sí sería capaz de detectar una discrepancia entre la regla anunciada y lo que realmente acepta el código. No apareció ninguna: con cadenas ASCII imprimibles, `matchesRegex` se comporta como se espera en los 1000 casos.

## Elías

## Martín

## Bugs encontrados

## Limitaciones
