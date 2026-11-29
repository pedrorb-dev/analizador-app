import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Optimización de código intermedio sobre la tabla de cuádruplos.
 *
 * Las transformaciones trabajan siempre sobre una copia de la entrada, de
 * modo que el código original generado por {@code GeneradorCodigoIntermedio}
 * (y por tanto el archivo .ci) permanece intacto.
 */
public class OptimizadorCodigo {

    /** Límite de iteraciones de los pases locales hasta alcanzar punto fijo. */
    private static final int MAX_ITERACIONES = 10;

    /** Instantánea del estado completo tras una pasada de reducción. */
    static class PasoReduccion {

        String nombre;
        List<GeneradorCodigoIntermedio.Cuadruplo> estado;

        PasoReduccion(String nombre,
                List<GeneradorCodigoIntermedio.Cuadruplo> estado) {
            this.nombre = nombre;
            this.estado = estado;
        }
    }

    /** Copia del código original. */
    private List<GeneradorCodigoIntermedio.Cuadruplo> original = new ArrayList<>();

    /** Pasos de reducción en orden cronológico (solo los que produjeron cambios). */
    private final List<PasoReduccion> pasos = new ArrayList<>();

    /** Expresión ya calculada: operandos y temporal que guarda su valor. */
    private static class ExpresionDisponible {

        final String op1;
        final String op2;
        final String temporal;

        ExpresionDisponible(String op1, String op2, String temporal) {
            this.op1 = op1;
            this.op2 = op2;
            this.temporal = temporal;
        }

        boolean usa(String nombre) {
            return op1.equals(nombre) || op2.equals(nombre);
        }
    }

    public List<GeneradorCodigoIntermedio.Cuadruplo> optimizar(
            List<GeneradorCodigoIntermedio.Cuadruplo> entrada) {

        List<GeneradorCodigoIntermedio.Cuadruplo> salida = new ArrayList<>();

        if (entrada == null) {
            original = new ArrayList<>();
            pasos.clear();
            return salida;
        }

        for (GeneradorCodigoIntermedio.Cuadruplo c : entrada) {
            salida.add(copiarCuadruplo(c));
        }

        original = copiar(salida);
        pasos.clear();

        for (int i = 0; i < MAX_ITERACIONES; i++) {
            boolean cambio = false;

            if (eliminarSubexpresionesComunes(salida)) {
                pasos.add(new PasoReduccion(
                        "Eliminación de subexpresiones comunes (CSE)", copiar(salida)));
                cambio = true;
            }

            if (propagarCopias(salida)) {
                pasos.add(new PasoReduccion("Propagación de copias", copiar(salida)));
                cambio = true;
            }

            cambio |= ejecutarSubbucleConstantes(salida);

            if (optimizarMirilla(salida)) {
                pasos.add(new PasoReduccion("Optimización de mirilla", copiar(salida)));
                cambio = true;
            }

            if (eliminarCodigoMuerto(salida)) {
                pasos.add(new PasoReduccion("Eliminación de código muerto", copiar(salida)));
                cambio = true;
            }

            if (!cambio) {
                break;
            }
        }

        return salida;
    }

    /**
     * Sub-bucle de constantes: propaga y pliega de forma alternada hasta que
     * no haya más cambios, registrando una instantánea por cada pasada que
     * produzca cambios para reducir rondas del punto fijo global.
     */
    private boolean ejecutarSubbucleConstantes(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        boolean cambioTotal = false;
        boolean cambio;

        do {
            cambio = false;

            if (propagarConstantes(lista)) {
                pasos.add(new PasoReduccion(
                        "Propagación de constantes", copiar(lista)));
                cambio = true;
                cambioTotal = true;
            }

            if (plegarConstantes(lista)) {
                pasos.add(new PasoReduccion(
                        "Plegado de constantes", copiar(lista)));
                cambio = true;
                cambioTotal = true;
            }
        } while (cambio);

        return cambioTotal;
    }

    /** Copia profunda de una lista de cuádruplos. */
    private List<GeneradorCodigoIntermedio.Cuadruplo> copiar(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        List<GeneradorCodigoIntermedio.Cuadruplo> copia = new ArrayList<>();

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            copia.add(copiarCuadruplo(c));
        }

        return copia;
    }

    /** Crea una copia independiente de un cuádruplo. */
    private GeneradorCodigoIntermedio.Cuadruplo copiarCuadruplo(
            GeneradorCodigoIntermedio.Cuadruplo c) {
        return new GeneradorCodigoIntermedio.Cuadruplo(
                c.op, c.arg1, c.arg2, c.resultado);
    }

    /**
     * Plegado de constantes: si un operador aritmético o relacional recibe
     * dos literales enteros, se sustituye por una asignación del valor
     * calculado. Los resultados booleanos se representan como 1 y 0.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se plegó al menos un cuádruplo
     */
    private boolean plegarConstantes(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        boolean cambio = false;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            if (!esOperadorPlegable(c.op)
                    || !esLiteralEntero(c.arg1)
                    || !esLiteralEntero(c.arg2)) {
                continue;
            }

            String valor = plegarOperacion(c.op,
                    Integer.parseInt(c.arg1), Integer.parseInt(c.arg2));

            if (valor == null) {
                continue;
            }

            c.op = "=";
            c.arg1 = valor;
            c.arg2 = "_";
            cambio = true;
        }

        return cambio;
    }

    /** Operadores aritméticos y relacionales susceptibles de plegado. */
    private boolean esOperadorPlegable(String op) {
        return op.equals("+") || op.equals("-") || op.equals("*")
                || op.equals("/") || op.equals("<") || op.equals(">")
                || op.equals("<=") || op.equals(">=") || op.equals("==")
                || op.equals("!=");
    }

    /** Indica si el texto es un literal entero sin signo (solo dígitos). */
    private boolean esLiteralEntero(String texto) {
        if (texto == null || texto.isEmpty()) {
            return false;
        }

        for (int i = 0; i < texto.length(); i++) {
            char ch = texto.charAt(i);

            if (ch < '0' || ch > '9') {
                return false;
            }
        }

        return true;
    }

    /**
     * Calcula el resultado del plegado. Devuelve null si no debe plegarse,
     * por ejemplo cuando el divisor es cero.
     */
    private String plegarOperacion(String op, int izq, int der) {
        switch (op) {
            case "+":
                return String.valueOf(izq + der);
            case "-":
                return String.valueOf(izq - der);
            case "*":
                return String.valueOf(izq * der);
            case "/":
                return der == 0 ? null : String.valueOf(izq / der);
            case "<":
                return izq < der ? "1" : "0";
            case ">":
                return izq > der ? "1" : "0";
            case "<=":
                return izq <= der ? "1" : "0";
            case ">=":
                return izq >= der ? "1" : "0";
            case "==":
                return izq == der ? "1" : "0";
            case "!=":
                return izq != der ? "1" : "0";
            default:
                return null;
        }
    }

    /**
     * Propagación de constantes: mantiene un mapa variable/temporal -> literal
     * y sustituye los usos posteriores conocidos. El mapa se descarta en
     * etiquetas y saltos, y se actualiza ante reasignaciones o lecturas.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se sustituyó algún operando
     */
    private boolean propagarConstantes(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, String> constantes = new HashMap<>();
        boolean cambio = false;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            if (esEtiqueta(c.op)) {
                constantes.clear();

            } else if (c.op.equals("irA")) {
                constantes.clear();

            } else if (c.op.equals("siFalso")) {
                cambio |= reemplazarArg1(c, constantes);
                constantes.clear();

            } else if (c.op.equals("leer")) {
                constantes.remove(c.resultado);

            } else if (c.op.equals("imprimir")) {
                cambio |= reemplazarArg1(c, constantes);

            } else if (c.op.equals("=")) {
                cambio |= reemplazarArg1(c, constantes);

                if (!c.resultado.equals("_")) {
                    if (esLiteralEntero(c.arg1)) {
                        constantes.put(c.resultado, c.arg1);
                    } else {
                        constantes.remove(c.resultado);
                    }
                }

            } else {
                cambio |= reemplazarArg1(c, constantes);
                cambio |= reemplazarArg2(c, constantes);

                if (!c.resultado.equals("_")) {
                    constantes.remove(c.resultado);
                }
            }
        }

        return cambio;
    }

    /** Sustituye el primer operando por su valor conocido, si lo hay. */
    private boolean reemplazarArg1(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> constantes) {

        if (constantes.containsKey(c.arg1)) {
            c.arg1 = constantes.get(c.arg1);
            return true;
        }

        return false;
    }

    /** Sustituye el segundo operando por su valor conocido, si lo hay. */
    private boolean reemplazarArg2(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> constantes) {

        if (constantes.containsKey(c.arg2)) {
            c.arg2 = constantes.get(c.arg2);
            return true;
        }

        return false;
    }

    /** Indica si el operador es la definición de una etiqueta (L#:). */
    private boolean esEtiqueta(String op) {
        return op.startsWith("L") && op.endsWith(":");
    }

    private boolean eliminarSubexpresionesComunes(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, ExpresionDisponible> disponibles = new HashMap<>();
        boolean cambio = false;

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);
            String op = c.op;

            if (esEtiqueta(op) || op.equals("irA") || op.equals("siFalso")) {
                disponibles.clear();

            } else if (op.equals("leer") || op.equals("=")) {
                invalidarClavesCon(disponibles, c.resultado);

            } else if (esOperadorExpresion(op)) {
                String clave = claveCanonica(op, c.arg1, c.arg2);
                ExpresionDisponible existente = disponibles.get(clave);

                if (existente != null && !existente.temporal.equals(c.resultado)) {
                    String viejo = c.resultado;
                    String nuevo = existente.temporal;

                    renombrar(lista, i + 1, viejo, nuevo);
                    lista.remove(i);
                    i--;
                    cambio = true;
                } else {
                    disponibles.put(clave,
                            new ExpresionDisponible(c.arg1, c.arg2, c.resultado));
                }
            }
        }

        return cambio;
    }

    /** Operadores aritméticos y relacionales que pueden ser subexpresiones. */
    private boolean esOperadorExpresion(String op) {
        return op.equals("+") || op.equals("-") || op.equals("*")
                || op.equals("/") || op.equals("<") || op.equals(">")
                || op.equals("<=") || op.equals(">=") || op.equals("==")
                || op.equals("!=");
    }

    /** Indica si el operador permite intercambiar sus operandos. */
    private boolean esConmutativo(String op) {
        return op.equals("+") || op.equals("*")
                || op.equals("==") || op.equals("!=");
    }

    /** Clave canónica de una expresión; ordena operandos si es conmutativa. */
    private String claveCanonica(String op, String arg1, String arg2) {
        if (esConmutativo(op) && arg1.compareTo(arg2) > 0) {
            return op + "#" + arg2 + "#" + arg1;
        }
        return op + "#" + arg1 + "#" + arg2;
    }

    /** Quita las expresiones disponibles que usan la variable reasignada. */
    private void invalidarClavesCon(
            Map<String, ExpresionDisponible> disponibles, String nombre) {

        disponibles.values().removeIf(expr -> expr.usa(nombre));
    }

    /** Renombra todas las apariciones de 'viejo' desde 'desde' en adelante. */
    private void renombrar(List<GeneradorCodigoIntermedio.Cuadruplo> lista,
            int desde, String viejo, String nuevo) {

        for (int j = desde; j < lista.size(); j++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(j);

            if (c.arg1.equals(viejo)) {
                c.arg1 = nuevo;
            }
            if (c.arg2.equals(viejo)) {
                c.arg2 = nuevo;
            }
            if (c.resultado.equals(viejo)) {
                c.resultado = nuevo;
            }
        }
    }

    /**
     * Propagación de copias: registra asignaciones a = b, sustituye los usos
     * posteriores de a por b y elimina la copia cuando a queda sin usos.
     * El mapa se descarta en etiquetas y saltos, y se invalida siempre que
     * se redefina alguna de las variables implicadas.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se sustituyó algún operando o se eliminó alguna copia
     */
    private boolean propagarCopias(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, String> copias = new HashMap<>();
        Set<String> sustituidas = new HashSet<>();
        boolean cambio = false;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            if (esEtiqueta(c.op)) {
                copias.clear();

            } else if (c.op.equals("irA")) {
                copias.clear();

            } else if (c.op.equals("siFalso")) {
                cambio |= reemplazarCopiaArg1(c, copias, sustituidas);
                copias.clear();

            } else if (c.op.equals("leer")) {
                invalidarCopia(c.resultado, copias);

            } else if (c.op.equals("imprimir")) {
                cambio |= reemplazarCopiaArg1(c, copias, sustituidas);

            } else if (c.op.equals("=")) {
                cambio |= reemplazarCopiaArg1(c, copias, sustituidas);
                invalidarCopia(c.resultado, copias);

                if (esCopia(c)) {
                    copias.put(c.resultado, resolverCopia(c.arg1, copias));
                }

            } else {
                cambio |= reemplazarCopiaArg1(c, copias, sustituidas);
                cambio |= reemplazarCopiaArg2(c, copias, sustituidas);
                invalidarCopia(c.resultado, copias);
            }
        }

        if (eliminarCopiasSustituidas(lista, sustituidas,
                contieneSaltoAtras(lista))) {
            cambio = true;
        }

        return cambio;
    }

    /** Indica si el cuádruplo es una copia de variable o temporal (a = b). */
    private boolean esCopia(GeneradorCodigoIntermedio.Cuadruplo c) {
        return c.op.equals("=")
                && !c.arg1.equals("_")
                && !c.resultado.equals("_")
                && !c.arg1.equals(c.resultado)
                && !esLiteralEntero(c.arg1);
    }

    /** Sustituye el primer operando por el destino de su copia, si hay una. */
    private boolean reemplazarCopiaArg1(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> copias, Set<String> sustituidas) {

        String originalArg = c.arg1;
        String destino = copias.get(originalArg);

        if (destino == null || destino.equals(originalArg)) {
            return false;
        }

        c.arg1 = destino;
        sustituidas.add(originalArg);
        return true;
    }

    /** Sustituye el segundo operando por el destino de su copia, si hay una. */
    private boolean reemplazarCopiaArg2(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> copias, Set<String> sustituidas) {

        String originalArg = c.arg2;
        String destino = copias.get(originalArg);

        if (destino == null || destino.equals(originalArg)) {
            return false;
        }

        c.arg2 = destino;
        sustituidas.add(originalArg);
        return true;
    }

    /** Resuelve una cadena de copias hasta su destino final, sin ciclos. */
    private String resolverCopia(String nombre, Map<String, String> copias) {
        String actual = nombre;
        Set<String> vistos = new HashSet<>();

        while (copias.containsKey(actual) && vistos.add(actual)) {
            actual = copias.get(actual);
        }

        return actual;
    }

    /** Invalida las copias que usan o producen la variable redefinida. */
    private void invalidarCopia(String nombre, Map<String, String> copias) {
        copias.remove(nombre);
        copias.values().removeIf(valor -> valor.equals(nombre));
    }

    /**
     * Elimina las copias cuyo destino fue sustituido en usos posteriores y
     * que ya no se lee en ninguna instrucción. Si hay un ciclo, también
     * cuentan las lecturas anteriores a la copia, porque el valor puede
     * necesitarse en la vuelta siguiente.
     */
    private boolean eliminarCopiasSustituidas(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista,
            Set<String> sustituidas, boolean haySaltoAtras) {

        boolean cambio = false;

        for (int i = lista.size() - 1; i >= 0; i--) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (!esCopia(c)
                    || !sustituidas.contains(c.resultado)
                    || seUsaDespues(c.resultado, lista, i, haySaltoAtras)) {
                continue;
            }

            lista.remove(i);
            cambio = true;
        }

        return cambio;
    }

    /**
     * Indica si un nombre se lee en otra instrucción. Si el programa contiene
     * un salto atrás (un ciclo), también cuentan las lecturas anteriores: un
     * valor definido en el cuerpo puede usarse en la iteración siguiente,
     * antes de su definición en el orden textual.
     */
    private boolean seUsaDespues(String nombre,
            List<GeneradorCodigoIntermedio.Cuadruplo> lista, int desde,
            boolean haySaltoAtras) {

        int inicio = haySaltoAtras ? 0 : desde + 1;

        for (int i = inicio; i < lista.size(); i++) {
            if (i == desde) {
                continue;
            }

            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (c.arg1.equals(nombre) || c.arg2.equals(nombre)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Indica si algún salto apunta a una etiqueta que aparece antes de él,
     * condición necesaria para que exista un ciclo en el código.
     */
    private boolean contieneSaltoAtras(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, Integer> posiciones = new HashMap<>();

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (esEtiqueta(c.op)) {
                posiciones.putIfAbsent(
                        c.op.substring(0, c.op.length() - 1), i);
            }
        }

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (!c.op.equals("irA") && !c.op.equals("siFalso")) {
                continue;
            }

            Integer pos = posiciones.get(c.resultado);

            if (pos != null && pos <= i) {
                return true;
            }
        }

        return false;
    }

    /**
     * Eliminación de código muerto: se descarta todo cuádruplo que defina un
     * valor nunca leído después, repitiendo en cascada hasta que no haya más
     * eliminaciones. Nunca se eliminan imprimir, leer, saltos ni etiquetas.
     * Al terminar se reenumeran las etiquetas y sus referencias.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se eliminó algún cuádruplo o se renumeró alguna etiqueta
     */
    private boolean eliminarCodigoMuerto(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        boolean cambio = false;

        while (true) {
            boolean cambioPasada = false;
            boolean haySaltoAtras = contieneSaltoAtras(lista);

            for (int i = lista.size() - 1; i >= 0; i--) {
                GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

                if (!esEliminable(c)
                        || seUsaDespues(c.resultado, lista, i, haySaltoAtras)) {
                    continue;
                }

                lista.remove(i);
                cambioPasada = true;
            }

            if (renumerarEtiquetas(lista)) {
                cambioPasada = true;
            }

            if (!cambioPasada) {
                break;
            }

            cambio = true;
        }

        return cambio;
    }

    /** Indica si el cuádruplo define un valor que podría resultar muerto. */
    private boolean esEliminable(GeneradorCodigoIntermedio.Cuadruplo c) {
        return !c.resultado.equals("_")
                && !c.op.equals("leer")
                && !c.op.equals("imprimir")
                && !c.op.equals("siFalso")
                && !c.op.equals("irA")
                && !esEtiqueta(c.op);
    }

    /**
     * Reenumera las etiquetas en orden de aparición y corrige las referencias
     * de siFalso e irA, que guardan la etiqueta destino en resultado.
     */
    private boolean renumerarEtiquetas(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, String> mapa = new HashMap<>();
        int num = 1;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            if (esEtiqueta(c.op)) {
                String antigua = c.op.substring(0, c.op.length() - 1);

                if (!mapa.containsKey(antigua)) {
                    mapa.put(antigua, "L" + num++);
                }
            }
        }

        boolean cambio = false;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            if (esEtiqueta(c.op)) {
                String nueva = mapa.get(c.op.substring(0, c.op.length() - 1))
                        + ":";

                if (!nueva.equals(c.op)) {
                    c.op = nueva;
                    cambio = true;
                }
            }

            if (c.op.equals("siFalso") || c.op.equals("irA")) {
                String nueva = mapa.get(c.resultado);

                if (nueva != null && !nueva.equals(c.resultado)) {
                    c.resultado = nueva;
                    cambio = true;
                }
            }
        }

        return cambio;
    }

    /**
     * Optimización de mirilla: simplificaciones algebraicas y cargas
     * redundantes en ventanas de dos cuádruplos contiguos, y eliminación de
     * saltos redundantes usando el mapa etiqueta -> posición.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se aplicó alguna transformación
     */
    private boolean optimizarMirilla(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        boolean cambio = false;

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo actual = lista.get(i);

            if (simplificarAlgebraica(actual)) {
                cambio = true;
            }

            if (i + 1 < lista.size()
                    && eliminarCargaRedundante(actual, lista.get(i + 1))) {
                cambio = true;
            }
        }

        if (simplificarSaltos(lista)) {
            cambio = true;
        }

        return cambio;
    }

    /**
     * Simplificaciones algebraicas locales: x + 0, 0 + x, x - 0, x * 1,
     * 1 * x y 0 * x se convierten en una asignación directa.
     */
    private boolean simplificarAlgebraica(
            GeneradorCodigoIntermedio.Cuadruplo c) {

        String valor = null;

        switch (c.op) {
            case "+":
                if (c.arg2.equals("0")) {
                    valor = c.arg1;
                } else if (c.arg1.equals("0")) {
                    valor = c.arg2;
                }
                break;

            case "-":
                if (c.arg2.equals("0")) {
                    valor = c.arg1;
                }
                break;

            case "*":
                if (c.arg2.equals("1")) {
                    valor = c.arg1;
                } else if (c.arg1.equals("1")) {
                    valor = c.arg2;
                } else if (c.arg1.equals("0") || c.arg2.equals("0")) {
                    valor = "0";
                }
                break;

            default:
                break;
        }

        if (valor == null || valor.equals("_")) {
            return false;
        }

        c.op = "=";
        c.arg1 = valor;
        c.arg2 = "_";
        return true;
    }

    /**
     * Carga redundante: t1 = x seguido de t2 = t1 se transforma en
     * t2 = x, de modo que t1 pueda desaparecer como código muerto.
     */
    private boolean eliminarCargaRedundante(
            GeneradorCodigoIntermedio.Cuadruplo actual,
            GeneradorCodigoIntermedio.Cuadruplo siguiente) {

        if (!actual.op.equals("=") || !siguiente.op.equals("=")) {
            return false;
        }

        if (actual.arg1.equals("_") || actual.resultado.equals("_")) {
            return false;
        }

        if (!siguiente.arg1.equals(actual.resultado)) {
            return false;
        }

        if (actual.arg1.equals(siguiente.resultado)) {
            return false;
        }

        siguiente.arg1 = actual.arg1;
        return true;
    }

    /**
     * Saltos redundantes: un irA a la etiqueta inmediatamente siguiente se
     * elimina, y un salto a una etiqueta que empieza con otro salto se
     * redirige al destino final de esa cadena.
     */
    private boolean simplificarSaltos(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        Map<String, Integer> posiciones = new HashMap<>();

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (esEtiqueta(c.op)) {
                posiciones.putIfAbsent(
                        c.op.substring(0, c.op.length() - 1), i);
            }
        }

        List<Integer> eliminar = new ArrayList<>();
        boolean cambio = false;

        for (int i = 0; i < lista.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (!c.op.equals("irA") && !c.op.equals("siFalso")) {
                continue;
            }

            Integer pos = posiciones.get(c.resultado);

            if (pos == null) {
                continue;
            }

            if (c.op.equals("irA") && pos == i + 1) {
                eliminar.add(i);
                cambio = true;
                continue;
            }

            String destino = seguirSaltos(c.resultado, pos, lista, posiciones);

            if (!destino.equals(c.resultado)) {
                c.resultado = destino;
                cambio = true;
            }
        }

        for (int i = eliminar.size() - 1; i >= 0; i--) {
            lista.remove(eliminar.get(i).intValue());
        }

        return cambio;
    }

    /** Sigue cadenas de saltos incondicionales hasta su destino final. */
    private String seguirSaltos(String destino, int pos,
            List<GeneradorCodigoIntermedio.Cuadruplo> lista,
            Map<String, Integer> posiciones) {

        String actual = destino;
        Set<String> vistos = new HashSet<>();

        while (pos + 1 < lista.size() && vistos.add(actual)) {
            GeneradorCodigoIntermedio.Cuadruplo siguiente = lista.get(pos + 1);

            if (!siguiente.op.equals("irA")) {
                break;
            }

            Integer nuevaPos = posiciones.get(siguiente.resultado);

            if (nuevaPos == null) {
                break;
            }

            actual = siguiente.resultado;
            pos = nuevaPos;
        }

        return actual;
    }

    /**
     * Formatea la lista de cuádruplos como una tabla numerada, con el mismo
     * encabezado y columnas que usa el archivo .ci.
     *
     * @param lista cuádruplos a mostrar
     * @return tabla de cuádruplos como texto
     */
    public String formatear(List<GeneradorCodigoIntermedio.Cuadruplo> lista) {
        StringBuilder sb = new StringBuilder();

        sb.append(String.format("%-4s | %-10s | %-10s | %-10s | %s\n",
                "No", "Operador", "Operando 1", "Operando 2", "Resultado"));
        sb.append("-----+------------+------------+------------+-----------\n");

        int num = 1;

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            sb.append(String.format("%-4d | %-10s | %-10s | %-10s | %s\n",
                    num, c.op, c.arg1, c.arg2, c.resultado));
            num++;
        }

        return sb.toString();
    }

    /** Informe de optimización: ORIGINAL y tabla completa por cada paso. */
    public String formatearInforme() {
        StringBuilder sb = new StringBuilder();

        sb.append("ORIGINAL\n");
        sb.append(formatear(original));

        for (PasoReduccion paso : pasos) {
            sb.append('\n');
            sb.append(paso.nombre).append('\n');
            sb.append(formatear(paso.estado));
        }

        return sb.toString();
    }
}
