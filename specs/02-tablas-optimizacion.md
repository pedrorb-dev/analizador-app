# SPEC 02 — Visualización tabular de la optimización

> **Estado:** Aprobado
> **Depende de:** SPEC 01 (se apoya en `OptimizadorCodigo.java` ya implementado)
> **Fecha:** 2026-11-18
> **Objetivo:** Reorganizar la presentación de la optimización de código en tablas de texto monospace — una tabla ANTES, una tabla por cada reducción aplicada y una tabla DESPUÉS — tanto en la GUI como en el archivo `.opt`, sustituyendo la salida textual actual.

## Alcance

**Incluido:**

- Tablas de texto monospace reutilizando el formato existente de `formatear()` (`No | Operador | Operando 1 | Operando 2 | Resultado`).
- Una tabla por cada reducción que produjo cambios, mostrando **solo** los cuádruplos afectados (delta), con columna de marca `-` (eliminado), `+` (agregado), `~` (modificado).
- Tabla ANTES (cuádruplos originales completos) y tabla DESPUÉS (cuádruplos optimizados completos).
- Mismo informe tabular en la GUI y en el archivo `.opt` (se elimina la traza técnica por iteraciones).
- Cubrir **todo** el programa, sin código fijado a la variable `c`.

**Fuera de alcance (specs futuros):**

- Cambiar las transformaciones: los pases y el ciclo de punto fijo quedan exactamente igual; solo cambia el **registro** y la **presentación**.
- Componentes Swing reales (`JTable`) o pestañas (`JTabbedPane`).
- Tabla por iteración del punto fijo (las iteraciones son detalle técnico, no visible al usuario).
- Interfaz para elegir manualmente qué reducciones mostrar.

## Modelo de datos

Se reutiliza el cuádruplo existente. Se reemplaza la traza textual (`PasoOptimizacion`/`traza`) por un registro estructurado del delta por reducción.

```java
// src/OptimizadorCodigo.java
enum Marca { ELIMINADO, AGREGADO, MODIFICADO }   // se imprime como -, +, ~

class CambioCuadruplo {
    Marca marca;
    GeneradorCodigoIntermedio.Cuadruplo cuadruplo;   // nuevo (+, ~) o eliminado (-)
    GeneradorCodigoIntermedio.Cuadruplo anterior;    // solo para ~ (opcional)
}

class Reduccion {
    String nombre;                                   // "Plegado de constantes", ...
    List<CambioCuadruplo> cambios;
}

// En OptimizadorCodigo:
private final List<Reduccion> reducciones;           // en orden de aplicación
private List<GeneradorCodigoIntermedio.Cuadruplo> optimizados; // resultado final
public String formatearInforme();                    // ANTES + tablas de reducción + DESPUÉS
```

Convenciones:

- Nombres de reducción (en el orden en que se ejecutan): **Plegado de constantes**, **Propagación de constantes**, **Eliminación de subexpresiones comunes (CSE)**, **Propagación de copias**, **Eliminación de código muerto**, **Optimización de mirilla**.
- Tabla ANTES/DESPUÉS: columnas `No | Operador | Operando 1 | Operando 2 | Resultado` (el `formatear()` actual).
- Tabla de reducción: columnas `Marca | Operador | Operando 1 | Operando 2 | Resultado` (sin índice). En filas `~`, se añade `(antes: ...)` con la forma previa.
- Los cambios se acumulan por nombre de reducción en orden de aparición, ignorando la iteración.
- Una reducción sin cambios no genera tabla.

## Plan de implementación

1. **Registro del delta por reducción.** Sustituir `PasoOptimizacion`/`traza` por `Reduccion`/`CambioCuadruplo` y un método `registrarCambio(nombre, marca, cuadruplo, anterior)`. Cada pase (`plegarConstantes`, `propagarConstantes`, `eliminarSubexpresionesComunes`, `propagarCopias`, `eliminarCodigoMuerto`, `optimizarMirilla`) registra los cuádruplos que elimina, agrega o modifica en el punto exacto donde aplica la transformación. _Verificación:_ compila y `formatearInforme()` lista las reducciones.

2. **Retener original y optimizado.** Guardar la lista optimizada final como campo (además del `original` ya existente) para que `formatearInforme()` emita ANTES y DESPUÉS. _Verificación:_ el informe incluye ambas tablas completas.

3. **Formateador de tablas.** Añadir `formatearDelta(Reduccion)` con columna `Marca`; reutilizar `formatear()` para ANTES/DESPUÉS. Añadir `formatearInforme()` que concatena: `ANTES` (tabla completa) → por cada reducción no vacía (título + tabla delta) → `DESPUÉS` (tabla completa). _Verificación:_ texto alineado en monospace.

4. **Cablear la GUI.** En `FramePrincipal.analizarArchivo`, sustituir el bloque `ANTES/PASOS/DESPUÉS` + resumen de `c` por una sola llamada a `optimizador.formatearInforme()`. Eliminar el código fijado a `c` (`extraerLineaAsignacion`, `lineaC`, ramas `tablaSem.containsKey("c")`). _Verificación:_ la GUI muestra las tablas sin mención de `c`.

5. **Reorganizar el `.opt`.** `archivoOpt(...)` escribe el mismo informe tabular de la GUI, sin la traza técnica por iteraciones. _Verificación:_ el `.opt` coincide con la sección de la GUI.

6. **Limpieza.** Quitar (o dejar sin uso) `obtenerResumenDe`, `obtenerTraza`, `obtenerTrazaDe`, `obtenerCadenaDe` y sus helpers una vez que nada los referencia. _Verificación:_ compila sin referencias rotas.

## Criterios de aceptación

- [ ] Compila con `javac -encoding UTF-8 -d build src/*.java`.
- [ ] La GUI muestra `ANTES` con la tabla completa de cuádruplos originales (`No | Operador | Operando 1 | Operando 2 | Resultado`).
- [ ] Entre ANTES y DESPUÉS aparece una tabla por cada reducción que cambió algo, con su título en español.
- [ ] Cada tabla de reducción solo contiene cuádruplos afectados, con columna `Marca` (`-`/`+`/`~`).
- [ ] Una reducción que no cambia nada no genera tabla.
- [ ] La GUI muestra `DESPUÉS` con la tabla completa optimizada.
- [ ] No queda código fijado a `c`: `pruebas/valido.txt` muestra las reducciones para `c` y `d` sin tratamiento especial.
- [ ] El `.opt` contiene las mismas tablas que la GUI y ya no la traza técnica por iteraciones.
- [ ] La salida de consola interpretada de `pruebas/valido.txt` no cambia (semántica preservada).
- [ ] El `.ci` se conserva intacto.

## Decisiones

- **Sí:** tablas de texto monospace reutilizando `formatear()`, no `JTable`.
- **Sí:** una tabla por reducción aplicada, solo las que cambian algo, agregadas por nombre (no por iteración).
- **Sí:** delta con marca `-`/`+`/`~`.
- **Sí:** reemplazar la salida textual `ANTES/PASOS/DESPUÉS` y el resumen de `c`.
- **Sí:** cubrir todo el programa, sin fijar `c`.
- **Sí:** `.opt` con el mismo informe tabular.
- **No:** cambiar las transformaciones (mismos pases, mismo punto fijo).
- **No:** `JTable`/`JTabbedPane` (rediseño mayor de UI, fuera de alcance).
- **No:** tabla por iteración.

## Riesgos

| Riesgo                                                                     | Mitigación                                                                                                                                                        |
| -------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Ruido en el delta por reenumeración de etiquetas al eliminar código muerto | Registrar el delta en el momento de cada transformación (no por diff de listas); reenumerar etiquetas una sola vez al final del pase.                             |
| Cambios repartidos entre iteraciones                                       | Acumular por nombre de reducción en orden de aparición, ignorando la iteración.                                                                                   |
| `d` en `valido.txt` es código muerto (no se imprime)                       | Se elimina en DESPUÉS (ejemplifica la reducción de código muerto); sus plegados/CSE sí se muestran en sus tablas. Para ver `d` en DESPUÉS, añadir `printInt(d);`. |
| Tablas desalineadas con operandos largos                                   | Mismo ancho fijo (`%-10s`) del `formatear()` actual, igual que `.ci`.                                                                                             |

## Qué NO incluye este spec

- Cambio de las transformaciones de optimización.
- Componentes Swing de tabla (`JTable`) o pestañas.
- Tabla por iteración del punto fijo.
- Interfaz para elegir manualmente qué reducciones mostrar.
- Cambios en `.ci`, `.tok`, `.tab`, `.dep`, `.arb`.
