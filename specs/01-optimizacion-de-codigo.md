# SPEC 01 — Optimización de código intermedio

> **Estado:** Aprobado
> **Depende de:** — (se apoya en el código ya existente `GeneradorCodigoIntermedio.java`)
> **Fecha:** 2026-11-16
> **Objetivo:** Implementar la fase de optimización de código intermedio que transforma la tabla de cuádruplos generada por `GeneradorCodigoIntermedio` mediante técnicas locales y de mirilla, y escribe el resultado en un archivo `.opt` mostrando el antes/después en la GUI.

## Alcance

**Incluido:**

- Nueva clase `src/OptimizadorCodigo.java` que recibe los cuádruplos crudos y devuelve una lista optimizada.
- Exponer los cuádruplos crudos desde `GeneradorCodigoIntermedio` (hoy la clase interna `Cuadruplo` es `private` y no hay acceso a la lista).
- Optimizaciones **locales**: plegado de constantes, propagación de constantes, propagación de copias, eliminación de código muerto.
- Optimizaciones **de mirilla**: simplificación algebraica, eliminación de código inalcanzable/saltos redundantes, eliminación de carga/almacenamiento redundante.
- Escritura del archivo `.opt` en la carpeta del fuente (mismo encabezado que `.ci`).
- Sección en la GUI con el **antes/después** de la optimización.

**Fuera de alcance (specs futuros):**

- Reducción de potencia (`2 * a` → `a + a`).
- Optimizaciones de **ciclos** (expansión de bucles, reducción de frecuencia/invariantes).
- Optimizaciones **globales** (movimiento de código, aplicación global de técnicas locales).
- Bloques básicos + diagrama de flujo de control (CFG).
- Generación de código objeto.

## Modelo de datos

Se reutiliza el cuádruplo ya existente; solo cambia su visibilidad (de `private` a visibilidad de paquete) para que `OptimizadorCodigo` pueda leerlo. No se introduce ninguna estructura persistente nueva.

```java
// src/GeneradorCodigoIntermedio.java (modificado)
// `private static class Cuadruplo` pasa a `static class Cuadruplo`
static class Cuadruplo {
    String op;         // + - * / < > <= >= == != = imprimir leer siFalso irA, o "L#:"
    String arg1;       // operando 1, o "_"
    String arg2;       // operando 2, o "_"
    String resultado;  // temporal t#, variable, etiqueta de destino, o "_"
}

// Nuevo método de acceso:
public List<Cuadruplo> obtenerListaCuadruplos();   // devuelve `cuadruplos`

// src/OptimizadorCodigo.java (nuevo)
public class OptimizadorCodigo {
    public List<Cuadruplo> optimizar(List<Cuadruplo> entrada); // lista nueva, la entrada no se toca
    public String formatear(List<Cuadruplo> lista);            // tabla numerada, mismo formato que .ci
}
```

Convenciones:

- Temporales `t1, t2, …`; etiquetas `L1, L2, …` (se definen con `op = "L#:"`).
- `siFalso` e `irA` referencian la etiqueta en `resultado`.
- `_` = operando no usado.
- Literales enteros: dígitos sin signo. El plegado solo aplica a operadores aritméticos/relacionales con **dos literales enteros**.
- `imprimir` y `leer` tienen efectos secundarios: **nunca se eliminan**.

## Plan de implementación

1. **Exponer los cuádruplos.** En `GeneradorCodigoIntermedio.java`, cambiar `private static class Cuadruplo` a `static class Cuadruplo` y añadir `obtenerListaCuadruplos()`. _Verificación:_ `javac -encoding UTF-8 -d build src/*.java` compila y la app funciona igual.

2. **Esqueleto del optimizador.** Crear `OptimizadorCodigo.java` con `optimizar()` que devuelva una copia idéntica de la entrada y `formatear()` que numere la tabla. _Verificación:_ compila y, cableado en la GUI, no cambia la salida.

3. **Plegado de constantes.** Recorrer los cuádruplos; si `op` es aritmético/relacional y `arg1` y `arg2` son literales enteros, calcular el resultado y sustituir el cuádruplo por `resultado = <valor>`. No plegar si el divisor es `0`. _Verificación:_ `x = 3 + 5;` produce `x = 8` sin `3 + 5`.

4. **Propagación de constantes.** Mantener un mapa `var → literal`; al ver `x = <literal>` se registra; se invalida ante reasignación, `leer x`, etiqueta o salto. Sustituir los usos posteriores conocidos. _Verificación:_ `x = 5; y = x + 1;` deja `y = 6`.

5. **Propagación de copias.** Al ver `a = b` (con `b` variable/temporal), registrar `a → b`, sustituir usos posteriores de `a` y eliminar `a = b` si `a` queda sin usos. _Verificación:_ `a = b; c = a;` deja `c = b` y elimina `a = b`.

6. **Eliminación de código muerto.** Marcar como muerto todo cuádruplo cuyo `resultado` (temporal o variable) no se lee en ninguna instrucción posterior; respetando que `imprimir`/`leer`/saltos/etiquetas nunca son muertos. Al final, reenumerar y corregir las referencias de etiquetas. _Verificación:_ un temporal asignado y nunca usado desaparece.

7. **Optimización de mirilla.** Ventana deslizante de 2–3 cuádruplos contiguos: simplificación algebraica (`x + 0`, `x - 0`, `x * 1`, `0 * x` → `x`/`0`), saltos redundantes (`irA` a la instrucción inmediata siguiente, salto hacia otro salto) y carga redundante (`t1 = x; t2 = t1` → `t2 = x`). _Verificación:_ `y = x + 0;` queda `y = x`.

8. **Integración en la GUI.** En `FramePrincipal.analizarArchivo`, tras generar el `.ci`, invocar el optimizador, añadir la sección `OPTIMIZACIÓN (ANTES/DESPUÉS)` al `txtaSalida` y escribir `nombre.opt` con un nuevo método `archivoOpt(...)`. _Verificación:_ aparece la sección y se crea el `.opt`; el `.ci` se conserva intacto.

## Criterios de aceptación

- [ ] Compila con `javac -encoding UTF-8 -d build src/*.java` sin errores.
- [ ] `x = 3 + 5;` genera en el `.opt` el valor `8`, sin la operación `3 + 5`.
- [ ] `x = 5; y = x + 1;` genera `6` en lugar de `x + 1`.
- [ ] Un temporal o variable cuyo valor nunca se usa después se elimina del `.opt`.
- [ ] `a = b; c = a;` deja `c = b` y elimina `a = b` si `a` no se usa.
- [ ] `y = x + 0;` queda como `y = x`.
- [ ] Un `irA` a la instrucción inmediatamente siguiente se elimina.
- [ ] `imprimir` y `leer` nunca se eliminan.
- [ ] El `.ci` original se conserva sin cambios.
- [ ] Se escribe `nombre.opt` en la carpeta del fuente, con encabezado igual al `.ci`.
- [ ] La GUI muestra la sección de optimización con el antes/después.
- [ ] Los programas de `pruebas/valido.txt` siguen sin errores y con la misma salida de consola (semántica preservada).

## Decisiones

- **Sí:** optimizar sobre los cuádruplos (no sobre el AST). Es lo que dicta la fase y reutiliza lo existente.
- **Sí:** pasada lineal, sin bloques básicos ni CFG.
- **Sí:** técnicas locales + de mirilla (7 transformaciones concretas).
- **No:** reducción de potencia. Poca ganancia real sobre cuádruplos didácticos; su forma general exige análisis de ciclos.
- **No:** optimizaciones de ciclos y globales. Requieren CFG y van en un spec aparte.
- **Sí:** conservar el `.ci` original y escribir el `.opt` como archivo separado.
- **No:** generación de código objeto (spec futuro).
- **Sí:** los pases locales se itinan hasta punto fijo con un límite de iteraciones, para evitar bucles infinitos.

## Riesgos

| Riesgo                                                      | Mitigación                                                                                |
| ----------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| Referencias de etiquetas rotas al eliminar instrucciones    | Reenumerar una sola vez al final de cada pase y recalcular el mapa `etiqueta → posición`. |
| Propagación de constantes/copias a través de saltos o ramas | Invalidar el mapa de constantes/copias ante `leer`, etiquetas, `siFalso` e `irA`.         |
| División por cero al plegar                                 | No plegar si el divisor es `0` (además el análisis semántico ya lo rechaza).              |
| Eliminar operaciones con efectos secundarios                | Regla explícita: `imprimir` y `leer` nunca son código muerto.                             |

## Qué NO incluye este spec

- Reducción de potencia.
- Optimizaciones de ciclos y globales (bloques básicos + CFG).
- Generación de código objeto.
- Interfaz para seleccionar manualmente qué pases aplicar.

Cada una de esas, si llega, va en su propio spec.
