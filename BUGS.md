# Defectos encontrados

Cada fallo real que encontramos con un test o con una herramienta se apunta aquí. El ID coincide con el número de la issue en GitHub (BUG-05 es la issue #5).

Los tests que lo demuestran llevan `@Tag("bug")` (en ArchUnit, `@ArchTag("bug")`) y un comentario `// BUG-XX`. Comprueban el comportamiento correcto, así que fallan mientras el defecto siga ahí. Para que el build normal no se rompa, `mvn test` no los ejecuta. Para lanzarlos (desde `StayWell/`):

```
mvn test -Dgroups=bug -DexcludedTestGroups=none
```

| ID | Clase / línea | Descripción | Detectado por (test) | Herramienta | Autor |
|----|---------------|-------------|----------------------|-------------|-------|
