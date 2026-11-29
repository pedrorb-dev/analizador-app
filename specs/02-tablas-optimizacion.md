# SPEC 02 — Visualización tabular de la optimización

> **Estado:** Aprobado (revisado 2026-11-19)
> **Depende de:** SPEC 01 (se apoya en `OptimizadorCodigo.java` ya implementado)
> **Fecha:** 2026-11-18
> **Objetivo:** Reorganizar la presentación de la optimización de código en tablas de texto monospace — una tabla `ORIGINAL` y, a continuación, una tabla completa por cada reducción que produjo cambios — tanto en la GUI como en el archivo `.opt`, de modo que la progresión de tablas permita comparar y entender qué cambia en cada paso.

## Alcance

**Incluido:**

- Tablas de texto monospace reutilizando el formato existente de `formatear()` (`No | Operador | Operando 1 | Operando 2 | Resultado`) para **todas** las tablas.
- Una primera tabla con el estado original, titulada `ORIGINAL`.
- Una tabla **completa** por cada reducción que produjo cambios, precedida por el nombre de la reducción como título. Cada tabla muestra el estado completo de los cuádruplos **después** de aplicar esa reducción (todas las filas resultantes), sin columna `Marca` y sin anotaciones `(antes: ...)`.
- La última tabla mostrada corresponde a la última reducción aplicada y representa el estado final optimizado (no se emite una sección `DESPUÉS` separada).
- Si ninguna reducción produce cambios, se muestra únicamente la tabla `ORIGINAL`, sin nota adicional.
- Mismo informe tabular en la GUI y en el archivo `.opt`.
- Cubrir **todo** el programa, sin código fijado a la variable `c`.

**Fuera de alcance (specs futuros):**

- Cambiar las transformaciones: los pases y el ciclo de punto fijo quedan exactamente igual; solo cambia el **registro** y la **presentación**.
- Componentes Swing reales (`JTable`) o pestañas (`JTabbedPane`).
- Interfaz para elegir manualmente qué reducciones mostrar.

## Modelo de datos y presentación

Se reutiliza el cuádruplo existente. Se reemplaza el registro de delta por marca (`Marca`/`CambioCuadruplo` con `anterior`) por un registro de **instantáneas (snapshots)** del estado completo tras cada paso de reducción que produjo cambios.

```java
// src/OptimizadorCodigo.java
class PasoReduccion {
    String nombre;                                           // "Plegado de constantes", ...
    List<GeneradorCodigoIntermedio.Cuadruplo> estado;        // copia profunda del estado completo tras el paso
}

// En OptimizadorCodigo:
private List<GeneradorCodigoIntermedio.Cuadruplo> original; // estado original (ya existente)
private final List<PasoReduccion> pasos;                     // en orden cronológico de aplicación
public String formatearInforme();                            // ORIGINAL + tabla completa por paso
```

Convenciones:

- Nombres de reducción (en el orden en que se ejecutan los pases): **Plegado de constantes**, **Propagación de constantes**, **Eliminación de subexpresiones comunes (CSE)**, **Propagación de copias**, **Eliminación de código muerto**, **Optimización de mirilla**.
- Todas las tablas usan las columnas `No | Operador | Operando 1 | Operando 2 | Resultado` (el `formatear()` actual).
- Para permitir una progresión secuencial comparable ("la tabla del paso anterior permite ver qué cambia"), se registra una instantánea del estado completo **después de cada pasada de reducción que produzca cambios**, en orden cronológico. Cada pasada que produce cambios genera un paso con el nombre de la reducción; si una misma reducción produce cambios en iteraciones posteriores, genera otro paso (otra tabla) con el mismo nombre.
- Una pasada/reducción que no produce cambios no genera tabla.
- No se emiten secciones `ANTES`/`DESPUÉS` ni columnas/marcas de delta (`-`/`+`/`~`) ni anotaciones `(antes: ...)`.

## Plan de implementación

1. **Registro de instantáneas por paso.** Sustituir el registro de delta (`Marca`/`CambioCuadruplo`/`Reduccion`/`registrarCambio` con marcas) por `PasoReduccion` y una lista `pasos`. Tras cada pasada de reducción que devuelva `true` (produjo cambios), capturar y almacenar una copia profunda del estado completo de la lista con el nombre de la reducción, en orden cronológico. _Verificación:_ compila y `formatearInforme()` refleja la secuencia de pasos.
2. **Retener estado original.** Conservar la lista `original` para emitir la tabla `ORIGINAL`. _Verificación:_ el informe comienza con `ORIGINAL` y la tabla completa original.
3. **Formateador del informe.** Actualizar `formatearInforme()` para emitir: `ORIGINAL` + `formatear(original)` seguido, por cada paso en orden, de una línea en blanco, el `nombre` del paso y `formatear(paso.estado)`. Si no hay pasos, emitir solo `ORIGINAL` y su tabla (sin nota). Eliminar `formatearDelta` y la conversión de marcas. _Verificación:_ texto alineado en monospace, sin `ANTES`/`DESPUÉS`/`Marca`/`(antes: ...)`.
4. **Cablear la GUI.** Mantener el uso de `optimizador.formatearInforme()` en `FramePrincipal.analizarArchivo` para la sección de optimización y para `codigoOptimizado`; el resultado debe ser el nuevo informe secuencial. _Verificación:_ la GUI muestra `ORIGINAL` y las tablas completas por paso.
5. **Reorganizar el `.opt`.** `archivoOpt(...)` escribe el mismo informe tabular de la GUI. _Verificación:_ el `.opt` coincide con la sección de la GUI.
6. **Limpieza.** Eliminar código ya sin uso derivado del modelo de delta/marcas (`Marca`, `CambioCuadruplo`, `Reduccion`, `formatearDelta`, `textoMarca`, parámetros/registro de marcas y anotaciones de `anterior`) y cualquier referencia rota. _Verificación:_ compila sin referencias rotas.

## Criterios de aceptación

- [ ] Compila con `javac -encoding UTF-8 -d build src/*.java`.
- [ ] La GUI muestra `ORIGINAL` con la tabla completa de cuádruplos originales (`No | Operador | Operando 1 | Operando 2 | Resultado`).
- [ ] Tras `ORIGINAL` aparece una tabla completa por cada reducción que produjo cambios, con su nombre en español como título.
- [ ] Cada tabla de reducción muestra el estado completo **después** de aplicar esa reducción, usando las columnas `No | Operador | Operando 1 | Operando 2 | Resultado`, sin columna `Marca` y sin anotaciones `(antes: ...)`.
- [ ] Una reducción/pasada que no produce cambios no genera tabla.
- [ ] La última tabla mostrada es la de la última reducción aplicada (estado final optimizado); no se emiten secciones `ANTES`/`DESPUÉS`.
- [ ] Si ninguna reducción produce cambios, solo se muestra la tabla `ORIGINAL`, sin nota.
- [ ] No queda código fijado a `c`: `pruebas/valido.txt` muestra las reducciones para `c` y `d` sin tratamiento especial.
- [ ] El `.opt` contiene las mismas tablas que la GUI.
- [ ] La salida de consola interpretada de `pruebas/valido.txt` no cambia (semántica preservada).
- [ ] El `.ci` se conserva intacto.

## Decisiones

- **Sí:** tablas de texto monospace reutilizando `formatear()`, no `JTable`.
- **Sí:** tabla `ORIGINAL` + una tabla completa por cada reducción que produjo cambios, en orden cronológico (pasos comparables con la tabla anterior).
- **Sí:** mostrar el estado completo después de cada reducción, sin columna `Marca` y sin anotaciones `(antes: ...)`.
- **Sí:** quitar secciones `ANTES`/`DESPUÉS`; la última tabla de reducción es el estado final. Si no hay cambios, solo `ORIGINAL` sin nota.
- **Sí:** cubrir todo el programa, sin fijar `c`.
- **Sí:** `.opt` con el mismo informe tabular que la GUI.
- **No:** cambiar las transformaciones (mismos pases, mismo punto fijo).
- **No:** `JTable`/`JTabbedPane` (rediseño mayor de UI, fuera de alcance).

## Riesgos

| Riesgo                                                                     | Mitigación                                                                                                                                              |
| -------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Una misma reducción produce cambios en iteraciones distintas              | Registrar una instantánea por cada pasada que produzca cambios, en orden cronológico, titulada con el nombre de la reducción (puede repetirse).         |
| Ruido por reenumeración de etiquetas al eliminar código muerto             | Registrar la instantánea al finalizar la pasada de reducción (tras su efecto completo en ese punto), manteniendo la lógica actual de reenumeración.      |
| `d` en `valido.txt` es código muerto (no se imprime)                       | Su eliminación se observará en la tabla del paso correspondiente; sus transformaciones previas aparecen en pasos anteriores.                             |
| Tablas desalineadas con operandos largos                                   | Mismo ancho fijo (`%-10s`) del `formatear()` actual, igual que `.ci`.                                                                                   |
| Informe más extenso al repetir la tabla completa en cada paso              | Aceptado por el objetivo de legibilidad/comparación; no se introduce paginación ni filtrado en este spec.                                                |

## Qué NO incluye este spec

- Cambio de las transformaciones de optimización.
- Componentes Swing de tabla (`JTable`) o pestañas.
- Interfaz para elegir manualmente qué reducciones mostrar.
- Cambios en `.ci`, `.tok`, `.tab`, `.dep`, `.arb`.
