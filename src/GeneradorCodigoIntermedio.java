import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Generación de código intermedio del lenguaje.
 *
 * Recorre el árbol sintáctico (AST) ya validado por el análisis semántico
 * y lo traduce a CUÁDRUPLOS, la representación clásica de código intermedio
 * en los compiladores. Cada cuádruplo es una tupla de cuatro elementos:
 *
 *     ( operador , operando 1 , operando 2 , resultado )
 *
 * Los operandos sin uso se escriben como "_" y los resultados parciales se
 * guardan en TEMPORALES (t1, t2, ...). El flujo de control se expresa con
 * saltos a ETIQUETAS (L1, L2, ...), que señalan el número de la instrucción
 * a la que se debe continuar.
 *
 * Traducción de cada instrucción:
 * - Asignación aritmética: los operandos se evalúan con una pila
 * (shunting-yard, respetando la prioridad * y / sobre + y -) y cada
 * reducción produce un cuádruplo con un temporal nuevo.
 * - Escritura (ponerConsola, printInt, printBool): ("imprimir", arg, _, _).
 * - Lectura (leerent, leercad, leerbol): ("leer", _, _, variable).
 * - Decisión SI: evaluación de la condición, salto si falsa y etiqueta
 * de fin del cuerpo.
 * - Ciclo MIENTRAS: etiqueta inicial, condición, salto de salida,
 * cuerpo y salto incondicional de retorno a la condición.
 */
public class GeneradorCodigoIntermedio {

    /**
     * Cuádruplo del código intermedio: operador y hasta tres operandos
     * (operando 1, operando 2 y resultado). Los no usados valen "_".
     */
    private static class Cuadruplo {

        String op;
        String arg1;
        String arg2;
        String resultado;

        Cuadruplo(String op, String arg1, String arg2, String resultado) {
            this.op = op;
            this.arg1 = arg1;
            this.arg2 = arg2;
            this.resultado = resultado;
        }
    }

    /** Cuádruplos generados, en orden de ejecución. */
    private final List<Cuadruplo> cuadruplos = new ArrayList<>();

    /** Contador para crear temporales nuevos (t1, t2, ...). */
    private int contadorTemporal = 1;

    /** Contador para crear etiquetas nuevas (L1, L2, ...). */
    private int contadorEtiqueta = 1;

    // =====================================================================
    // Punto de entrada
    // =====================================================================

    /**
     * Genera el código intermedio (cuádruplos) del programa completo.
     *
     * Solo debe invocarse cuando el análisis semántico terminó sin errores,
     * de modo que toda variable usada ya está declarada y los tipos son
     * correctos.
     *
     * @param raiz raíz del árbol sintáctico (PROGRAMA)
     * @return lista con el texto de cada cuádruplo generado
     */
    public List<String> generar(NodoArbol raiz) {
        cuadruplos.clear();
        contadorTemporal = 1;
        contadorEtiqueta = 1;

        if (raiz == null) {
            return new ArrayList<String>();
        }

        for (NodoArbol hijo : raiz.getHijos()) {
            if (hijo.getNombre().startsWith("SECCION CODIGO")) {
                for (NodoArbol instr : hijo.getHijos()) {
                    generarInstruccion(instr);
                }
            }
        }

        List<String> texto = new ArrayList<>();

        int num = 1;

        for (Cuadruplo c : cuadruplos) {
            texto.add(num + ". (" + c.op + ", " + c.arg1 + ", "
                    + c.arg2 + ", " + c.resultado + ")");
            num++;
        }

        return texto;
    }

    /**
     * Devuelve los cuádruplos como texto: primero el código legible en
     * notación de tres direcciones y después la tabla de cuádruplos.
     */
    public String obtenerCodigo() {
        return textoLegible() + "\n" + textoCuadruplos();
    }

    /** Devuelve solo la tabla de cuádruplos, con columnas y numeración. */
    public String obtenerCuadruplos() {
        return textoCuadruplos();
    }

    // =====================================================================
    // Texto de salida
    // =====================================================================

    /** Reconstruye el código en notación legible de tres direcciones. */
    private String textoLegible() {
        StringBuilder sb = new StringBuilder();

        for (Cuadruplo c : cuadruplos) {
            if (c.op.startsWith("L") && c.op.endsWith(":")) {
                sb.append(c.op).append("\n");
            } else if (c.op.equals("=")) {
                sb.append(c.resultado).append(" = ").append(c.arg1).append("\n");
            } else if (c.op.equals("imprimir")) {
                sb.append("imprimir ").append(c.arg1).append("\n");
            } else if (c.op.equals("leer")) {
                sb.append("leer ").append(c.resultado).append("\n");
            } else if (c.op.equals("irA")) {
                sb.append("irA ").append(c.resultado).append("\n");
            } else if (c.op.equals("siFalso")) {
                sb.append("siFalso ").append(c.arg1)
                        .append(" irA ").append(c.resultado).append("\n");
            } else {
                sb.append(c.resultado).append(" = ").append(c.arg1)
                        .append(" ").append(c.op).append(" ")
                        .append(c.arg2).append("\n");
            }
        }

        return sb.toString();
    }

    /** Escribe la tabla de cuádruplos numerada, con encabezado y columnas. */
    private String textoCuadruplos() {
        StringBuilder sb = new StringBuilder();

        sb.append(String.format("%-4s | %-10s | %-10s | %-10s | %s\n",
                "No", "Operador", "Operando 1", "Operando 2", "Resultado"));
        sb.append(
                "-----+------------+------------+------------+-----------\n");

        int num = 1;

        for (Cuadruplo c : cuadruplos) {
            sb.append(String.format("%-4d | %-10s | %-10s | %-10s | %s\n",
                    num, c.op, c.arg1, c.arg2, c.resultado));
            num++;
        }

        return sb.toString();
    }

    /**
     * Agrega un cuádruplo a la lista. El número del cuádruplo es su
     * posición en la tabla (la instrucción 1 es la posición 0).
     */
    private void emitir(String op, String arg1, String arg2, String resultado) {
        cuadruplos.add(new Cuadruplo(op, arg1, arg2, resultado));
    }

    // =====================================================================
    // Instrucciones
    // =====================================================================

    /** Traduce cada tipo de instrucción a cuádruplos. */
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

    /**
     * Asignación: se evalúa la expresión y se almacena en la variable.
     *
     *     ( = , expresión , _ , variable )
     */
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

        if (operando != null) {
            emitir("=", operando, "_", nombreVar);
        }
    }

    /** Escritura en consola: ( imprimir , expresión , _ , _ ). */
    private void generarImprimir(NodoArbol instr) {
        for (NodoArbol hijo : instr.getHijos()) {
            if (!hijo.getNombre().equals("Expresión")) {
                continue;
            }

            String operando = evaluarExpresion(hijo);

            if (operando != null) {
                emitir("imprimir", operando, "_", "_");
            }
        }
    }

    /** Lectura de teclado: ( leer , _ , _ , variable ). */
    private void generarLectura(NodoArbol instr) {
        for (NodoArbol hijo : instr.getHijos()) {
            if (!hijo.getNombre().startsWith("Variable:")) {
                continue;
            }

            String nombreVar = hijo.getNombre()
                    .substring("Variable:".length()).trim();

            emitir("leer", "_", "_", nombreVar);
        }
    }

    /**
     * Decisión SI: se evalúa la condición en un temporal; si es falsa se
     * salta a la etiqueta que sigue al cuerpo.
     *
     *     ( opRel , izq , der , t )
     *     ( siFalso , t , _ , L )
     *     ... cuerpo ...
     *     ( L: , _ , _ , _ )
     */
    private void generarCondicional(NodoArbol instr) {
        String cond = evaluarCondicion(instr);

        String etiquetaFin = nuevaEtiqueta();

        if (cond != null) {
            emitir("siFalso", cond, "_", etiquetaFin);
        }

        generarCuerpo(instr);
        emitir(etiquetaFin + ":", "_", "_", "_");
    }

    /**
     * Ciclo MIENTRAS: la condición se reevalúa en cada vuelta.
     *
     *     ( L1: , _ , _ , _ )
     *     ( opRel , izq , der , t )
     *     ( siFalso , t , _ , L2 )
     *     ... cuerpo ...
     *     ( irA , _ , _ , L1 )
     *     ( L2: , _ , _ , _ )
     */
    private void generarBucle(NodoArbol instr) {
        String etiquetaInicio = nuevaEtiqueta();
        String etiquetaFin = nuevaEtiqueta();

        emitir(etiquetaInicio + ":", "_", "_", "_");

        String cond = evaluarCondicion(instr);

        if (cond != null) {
            emitir("siFalso", cond, "_", etiquetaFin);
        }

        generarCuerpo(instr);
        emitir("irA", "_", "_", etiquetaInicio);
        emitir(etiquetaFin + ":", "_", "_", "_");
    }

    /** Genera los cuádruplos de todas las instrucciones del cuerpo de un SI o MIENTRAS. */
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
     * temporal que contiene su resultado (los cuádruplos de la condición
     * se emiten durante la evaluación).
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
        emitir(opRel, izq, der, temporal);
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
     * (* y / antes que + y -); cada reducción emite un cuádruplo del tipo
     * ( op , a , b , t ) con un temporal nuevo.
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
     * Un paso de reducción: desapila dos operandos y un operador, emite el
     * cuádruplo con un temporal nuevo y vuelve a apilar el resultado.
     */
    private void reducir(Deque<String> operadores, Deque<String> operandos) {
        String op = operadores.pop();
        String der = operandos.isEmpty() ? null : operandos.pop();
        String izq = operandos.isEmpty() ? null : operandos.pop();

        if (izq == null || der == null) {
            return;
        }

        String temporal = nuevoTemporal();
        emitir(op, izq, der, temporal);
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
