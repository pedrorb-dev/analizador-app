import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Generación de código intermedio del lenguaje.
 *
 * Recorre el árbol sintáctico (AST) ya validado por el análisis semántico
 * y lo traduce a CÓDIGO DE TRES DIRECCIONES, el modelo clásico de código
 * intermedio: cada instrucción combina como máximo dos operandos y un
 * operador, usando TEMPORALES (t1, t2, ...) para los resultados parciales
 * y ETIQUETAS (L1, L2, ...) para el flujo de control.
 *
 * Traducción de cada instrucción:
 * - Asignación aritmética: los operandos se evalúan con una pila
 * (shunting-yard, respetando la prioridad * y / sobre + y -) y cada
 * reducción produce una instrucción con un temporal nuevo.
 * - Escritura (ponerConsola, printInt, printBool): "imprimir <operando>".
 * - Lectura (leerent, leercad, leerbol): "leer <variable>".
 * - Decisión SI: "siFalso <cond> irA <etiqueta>" y al final del cuerpo la
 * etiqueta.
 * - Ciclo MIENTRAS: etiqueta inicial, condición, salto de salida,
 * cuerpo y salto incondicional de retorno a la condición.
 */
public class GeneradorCodigoIntermedio {

    /** Instrucciones de código intermedio generadas, en orden. */
    private final List<String> instrucciones = new ArrayList<>();

    /** Contador para crear temporales nuevos (t1, t2, ...). */
    private int contadorTemporal = 1;

    /** Contador para crear etiquetas nuevas (L1, L2, ...). */
    private int contadorEtiqueta = 1;

    // =====================================================================
    // Punto de entrada
    // =====================================================================

    /**
     * Genera el código intermedio del programa completo.
     *
     * Solo debe invocarse cuando el análisis semántico terminó sin errores,
     * de modo que toda variable usada ya está declarada y los tipos son
     * correctos.
     *
     * @param raiz raíz del árbol sintáctico (PROGRAMA)
     * @return lista de instrucciones de código de tres direcciones
     */
    public List<String> generar(NodoArbol raiz) {
        instrucciones.clear();
        contadorTemporal = 1;
        contadorEtiqueta = 1;

        if (raiz == null) {
            return instrucciones;
        }

        for (NodoArbol hijo : raiz.getHijos()) {
            if (hijo.getNombre().startsWith("SECCION CODIGO")) {
                for (NodoArbol instr : hijo.getHijos()) {
                    generarInstruccion(instr);
                }
            }
        }

        return instrucciones;
    }

    /** Devuelve el código intermedio generado como texto, una instrucción por renglón. */
    public String obtenerCodigo() {
        StringBuilder sb = new StringBuilder();

        for (String ins : instrucciones) {
            sb.append(ins).append("\n");
        }

        return sb.toString();
    }

    // =====================================================================
    // Instrucciones
    // =====================================================================

    /** Traduce cada tipo de instrucción a código de tres direcciones. */
    private void generarInstruccion(NodoArbol instr) {
        String nombre = instr.getNombre();

        if (nombre.equals("Asignación")) {
            generarAsignacion(instr);

        } else if (nombre.equals("Imprimir en consola")
                || nombre.startsWith("Imprimir entero:")
                || nombre.startsWith("Imprimir booleano:")) {
            generarImprimir(instr);

        } else if (nombre.startsWith("Lectura:")) {
            generarLectura(instr);

        } else if (nombre.equals("Condicional SI")) {
            generarCondicional(instr);

        } else if (nombre.equals("Bucle MIENTRAS")) {
            generarBucle(instr);
        }
    }

    /** Asignación: se evalúa la expresión y se almacena en la variable. */
    private void generarAsignacion(NodoArbol instr) {
        String nombreVar = null;
        NodoArbol nodoExpr = null;

        for (NodoArbol hijo : instr.getHijos()) {
            if (hijo.getNombre().startsWith("Variable:")) {
                nombreVar = hijo.getNombre()
                        .substring("Variable:".length()).trim();
            } else if (hijo.getNombre().equals("Expresión")) {
                nodoExpr = hijo;
            }
        }

        if (nombreVar == null || nodoExpr == null) {
            return;
        }

        String operando = evaluarExpresion(nodoExpr);

        // "a = 10" o "a = b" si la expresión es un solo operando;
        // si hubo operaciones aritméticas, ya quedó en un temporal.
        if (operando != null) {
            instrucciones.add(nombreVar + " = " + operando);
        }
    }

    /** Escritura en consola: "imprimir <operando>". */
    private void generarImprimir(NodoArbol instr) {
        for (NodoArbol hijo : instr.getHijos()) {
            if (!hijo.getNombre().equals("Expresión")) {
                continue;
            }

            String operando = evaluarExpresion(hijo);

            if (operando != null) {
                instrucciones.add("imprimir " + operando);
            }
        }
    }

    /** Lectura de teclado: "leer <variable>". */
    private void generarLectura(NodoArbol instr) {
        for (NodoArbol hijo : instr.getHijos()) {
            if (!hijo.getNombre().startsWith("Variable:")) {
                continue;
            }

            String nombreVar = hijo.getNombre()
                    .substring("Variable:".length()).trim();

            instrucciones.add("leer " + nombreVar);
        }
    }

    /**
     * Decisión SI: se evalúa la condición en un temporal; si es falsa se
     * salta a la etiqueta que sigue al cuerpo.
     *
     *     t = izq op der
     *     siFalso t irA L
     *     ... cuerpo ...
     *     L:
     */
    private void generarCondicional(NodoArbol instr) {
        String cond = evaluarCondicion(instr);

        String etiquetaFin = nuevaEtiqueta();

        if (cond != null) {
            instrucciones.add("siFalso " + cond + " irA " + etiquetaFin);
        }

        generarCuerpo(instr);
        instrucciones.add(etiquetaFin + ":");
    }

    /**
     * Ciclo MIENTRAS: la condición se reevalúa en cada vuelta.
     *
     *     L1:
     *     t = izq op der
     *     siFalso t irA L2
     *     ... cuerpo ...
     *     irA L1
     *     L2:
     */
    private void generarBucle(NodoArbol instr) {
        String etiquetaInicio = nuevaEtiqueta();
        String etiquetaFin = nuevaEtiqueta();

        instrucciones.add(etiquetaInicio + ":");

        String cond = evaluarCondicion(instr);

        if (cond != null) {
            instrucciones.add("siFalso " + cond + " irA " + etiquetaFin);
        }

        generarCuerpo(instr);
        instrucciones.add("irA " + etiquetaInicio);
        instrucciones.add(etiquetaFin + ":");
    }

    /** Genera el código de todas las instrucciones del cuerpo de un SI o MIENTRAS. */
    private void generarCuerpo(NodoArbol instr) {
        for (NodoArbol hijo : instr.getHijos()) {
            if (hijo.getNombre().startsWith("Cuerpo")) {
                for (NodoArbol ins : hijo.getHijos()) {
                    generarInstruccion(ins);
                }
            }
        }
    }

    /**
     * Evalúa la condición relacional de un SI o MIENTRAS y devuelve el
     * operando que la contiene (un temporal, salvo que ambos lados sean
     * operandos simples).
     */
    private String evaluarCondicion(NodoArbol instr) {
        NodoArbol exprIzq = null;
        NodoArbol exprDer = null;
        String opRel = null;

        for (NodoArbol hijo : instr.getHijos()) {
            if (hijo.getNombre().equals("Expresión")) {
                if (exprIzq == null) {
                    exprIzq = hijo;
                } else {
                    exprDer = hijo;
                }
            } else if (hijo.getNombre().startsWith("Operador relacional:")) {
                opRel = hijo.getNombre()
                        .substring("Operador relacional:".length()).trim();
            }
        }

        if (exprIzq == null || exprDer == null || opRel == null) {
            return null;
        }

        String izq = evaluarExpresion(exprIzq);
        String der = evaluarExpresion(exprDer);

        if (izq == null || der == null) {
            return null;
        }

        String temporal = nuevoTemporal();
        instrucciones.add(temporal + " = " + izq + " " + opRel + " " + der);
        return temporal;
    }

    // =====================================================================
    // Evaluación de expresiones aritméticas (shunting-yard)
    // =====================================================================

    /**
     * Evalúa una expresión aritmética y devuelve el operando que contiene su
     * resultado: el propio literal o variable si no hay operaciones, o el
     * último temporal generado si la expresión combina varios operandos.
     *
     * Los operandos se apilan y los operadores se reducen con prioridad
     * (* y / antes que + y -); cada reducción escribe una instrucción del
     * tipo "t1 = a * b" con un temporal nuevo.
     */
    private String evaluarExpresion(NodoArbol exp) {
        if (exp == null || !exp.getNombre().equals("Expresión")) {
            return null;
        }

        Deque<String> operadores = new ArrayDeque<>();
        Deque<String> operandos = new ArrayDeque<>();

        for (NodoArbol hijo : exp.getHijos()) {
            String nombre = hijo.getNombre();

            if (nombre.startsWith("Valor:")) {
                // Literal o variable: se apila tal cual.
                operandos.push(nombre.substring("Valor:".length()).trim());

            } else if (nombre.equals("Expresión")) {
                // Subexpresión entre paréntesis.
                String sub = evaluarExpresion(hijo);

                if (sub != null) {
                    operandos.push(sub);
                }

            } else if (nombre.startsWith("Operador:")) {
                String op = nombre.substring("Operador:".length()).trim();

                // Reduce mientras el operador pendiente tenga mayor o igual
                // prioridad, para respetar la precedencia de la aritmética.
                while (!operadores.isEmpty()
                        && prioridad(operadores.peek()) >= prioridad(op)) {
                    reducir(operadores, operandos);
                }

                operadores.push(op);
            }
        }

        while (!operadores.isEmpty()) {
            reducir(operadores, operandos);
        }

        return operandos.isEmpty() ? null : operandos.pop();
    }

    /**
     * Un paso de reducción: desapila dos operandos y un operador, escribe la
     * instrucción con un temporal nuevo y vuelve a apilar el resultado.
     */
    private void reducir(Deque<String> operadores, Deque<String> operandos) {
        String op = operadores.pop();
        String der = operandos.isEmpty() ? null : operandos.pop();
        String izq = operandos.isEmpty() ? null : operandos.pop();

        if (izq == null || der == null) {
            return;
        }

        String temporal = nuevoTemporal();
        instrucciones.add(temporal + " = " + izq + " " + op + " " + der);
        operandos.push(temporal);
    }

    /** Prioridad de los operadores aritméticos: * y / por encima de + y -. */
    private int prioridad(String op) {
        return (op.equals("*") || op.equals("/")) ? 2 : 1;
    }

    // =====================================================================
    // Temporales y etiquetas
    // =====================================================================

    /** Crea y devuelve un temporal nuevo (t1, t2, ...). */
    private String nuevoTemporal() {
        return "t" + contadorTemporal++;
    }

    /** Crea y devuelve una etiqueta nueva (L1, L2, ...). */
    private String nuevaEtiqueta() {
        return "L" + contadorEtiqueta++;
    }
}
