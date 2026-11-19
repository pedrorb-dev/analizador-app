import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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

    /** Copia del código original, usada para explicar la cadena de una variable. */
    private List<GeneradorCodigoIntermedio.Cuadruplo> original = new ArrayList<>();

    /** Renombramientos hechos por CSE, para seguir la traza de una variable. */
    private final Map<String, String> renombres = new HashMap<>();

    /** Registro estructurado de las transformaciones aplicadas. */
    private final List<PasoOptimizacion> traza = new ArrayList<>();

    /** Un cambio concreto aplicado por un pase en una iteración. */
    private static class PasoOptimizacion {

        final int iteracion;
        final String nombre;
        final String detalle;

        PasoOptimizacion(int iteracion, String nombre, String detalle) {
            this.iteracion = iteracion;
            this.nombre = nombre;
            this.detalle = detalle;
        }
    }

    /** Iteración actual del ciclo de punto fijo. */
    private int iteracion = 0;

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
            return salida;
        }

        for (GeneradorCodigoIntermedio.Cuadruplo c : entrada) {
            salida.add(new GeneradorCodigoIntermedio.Cuadruplo(
                    c.op, c.arg1, c.arg2, c.resultado));
        }

        original = copiar(salida);
        renombres.clear();
        traza.clear();
        iteracion = 0;
        traza.add(new PasoOptimizacion(0, "Inicio",
                salida.size() + " cuádruplos"));

        for (int i = 0; i < MAX_ITERACIONES; i++) {
            iteracion = i + 1;

            boolean cambio = plegarConstantes(salida);

            if (propagarConstantes(salida)) {
                cambio = true;
            }

            if (eliminarSubexpresionesComunes(salida)) {
                cambio = true;
            }

            if (propagarCopias(salida)) {
                cambio = true;
            }

            if (eliminarCodigoMuerto(salida)) {
                cambio = true;
            }

            if (optimizarMirilla(salida)) {
                cambio = true;
            }

            if (!cambio) {
                break;
            }
        }

        traza.add(new PasoOptimizacion(0, "Fin",
                salida.size() + " cuádruplos"));
        return salida;
    }

    /** Copia profunda de una lista de cuádruplos. */
    private List<GeneradorCodigoIntermedio.Cuadruplo> copiar(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        List<GeneradorCodigoIntermedio.Cuadruplo> copia = new ArrayList<>();

        for (GeneradorCodigoIntermedio.Cuadruplo c : lista) {
            copia.add(new GeneradorCodigoIntermedio.Cuadruplo(
                    c.op, c.arg1, c.arg2, c.resultado));
        }

        return copia;
    }

    /** Añade un cambio a la traza, indicando la iteración que lo produjo. */
    private void registrar(String paso, String detalle) {
        traza.add(new PasoOptimizacion(iteracion, paso, detalle));
    }

    /** Representa un cuádruplo con la misma notación legible del .ci. */
    private String textoCuadruplo(GeneradorCodigoIntermedio.Cuadruplo c) {
        if (esEtiqueta(c.op)) {
            return c.op;
        }
        if (c.op.equals("=")) {
            return c.resultado + " = " + c.arg1;
        }
        if (c.op.equals("imprimir")) {
            return "imprimir " + c.arg1;
        }
        if (c.op.equals("leer")) {
            return "leer " + c.resultado;
        }
        if (c.op.equals("irA")) {
            return "irA " + c.resultado;
        }
        if (c.op.equals("siFalso")) {
            return "siFalso " + c.arg1 + " irA " + c.resultado;
        }
        return c.resultado + " = " + c.arg1 + " " + c.op + " " + c.arg2;
    }

    /** Devuelve toda la traza de optimización como texto. */
    public String obtenerTraza() {
        return formatearTraza(traza);
    }

    /** Devuelve los cuádruplos originales que intervienen en una variable. */
    public String obtenerCadenaDe(String variable) {
        Set<String> nombres = nombresRelacionados(variable, false);

        if (nombres.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        int limite = original.size() - 1;

        for (int i = 0; i < original.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = original.get(i);

            if (c.op.equals("imprimir") && c.arg1.equals(variable)) {
                limite = i;
                break;
            }
        }

        for (int i = 0; i <= limite; i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = original.get(i);

            if (nombres.contains(c.resultado)
                    || (c.op.equals("imprimir") && nombres.contains(c.arg1))) {
                sb.append("    ").append(textoCuadruplo(c)).append('\n');
            }
        }

        return sb.toString();
    }

    /** Devuelve solo los cambios de la traza relacionados con una variable. */
    public String obtenerTrazaDe(String variable) {
        Set<String> nombres = expandirConRenombres(
                nombresRelacionados(variable, true));
        List<PasoOptimizacion> filtrados = new ArrayList<>();

        for (PasoOptimizacion paso : traza) {
            if (mencionaAlgunNombre(paso.detalle, nombres)) {
                filtrados.add(paso);
            }
        }

        return formatearTraza(filtrados);
    }

    /** Presenta la traza agrupada por iteraciones y numerada. */
    private String formatearTraza(List<PasoOptimizacion> pasos) {
        StringBuilder sb = new StringBuilder();
        int iteracionActual = -1;
        int numero = 0;

        for (PasoOptimizacion paso : pasos) {
            if (paso.iteracion == 0) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(paso.nombre).append(": ")
                        .append(paso.detalle).append('\n');
                continue;
            }

            if (paso.iteracion != iteracionActual) {
                if (iteracionActual != -1) {
                    sb.append('\n');
                }
                sb.append("Iteración ").append(paso.iteracion).append('\n');
                iteracionActual = paso.iteracion;
                numero = 0;
            }

            numero++;
            sb.append("  ").append(numero).append(") ")
                    .append(paso.nombre).append('\n')
                    .append("     ").append(paso.detalle).append('\n');
        }

        return sb.toString();
    }

    /** Nombres definidos en el código original que alimentan la variable. */
    private Set<String> nombresRelacionados(String variable,
            boolean soloTemporales) {
        Set<String> nombres = new HashSet<>();
        Set<String> definidos = new HashSet<>();

        if (variable == null || variable.isEmpty()) {
            return nombres;
        }

        for (GeneradorCodigoIntermedio.Cuadruplo c : original) {
            if (!c.resultado.equals("_")) {
                definidos.add(c.resultado);
            }
        }

        nombres.add(variable);
        boolean cambio;

        do {
            cambio = false;

            for (int i = original.size() - 1; i >= 0; i--) {
                GeneradorCodigoIntermedio.Cuadruplo c = original.get(i);

                if (!nombres.contains(c.resultado)) {
                    continue;
                }

                if (definidos.contains(c.arg1)
                        && (!soloTemporales || esTemporal(c.arg1)
                                || c.arg1.equals(variable))
                        && nombres.add(c.arg1)) {
                    cambio = true;
                }
                if (definidos.contains(c.arg2)
                        && (!soloTemporales || esTemporal(c.arg2)
                                || c.arg2.equals(variable))
                        && nombres.add(c.arg2)) {
                    cambio = true;
                }
            }
        } while (cambio);

        return nombres;
    }

    /** Indica si el nombre es un temporal generado (t1, t2, ...). */
    private boolean esTemporal(String nombre) {
        return nombre != null && nombre.length() > 1
                && nombre.charAt(0) == 't'
                && Character.isDigit(nombre.charAt(1));
    }

    /** Dato simbólico de un nombre dentro de la cadena de una variable. */
    private static class DatoCadena {

        final String op;
        final String arg1;
        final String arg2;
        final String expresion;
        final Integer valor;

        DatoCadena(String op, String arg1, String arg2,
                String expresion, Integer valor) {
            this.op = op;
            this.arg1 = arg1;
            this.arg2 = arg2;
            this.expresion = expresion;
            this.valor = valor;
        }
    }

    /** Un renglón del resumen legible: título y, opcionalmente, detalle. */
    private static class RenglonResumen {

        final String titulo;
        final String detalle;

        RenglonResumen(String titulo, String detalle) {
            this.titulo = titulo;
            this.detalle = detalle;
        }
    }

    /**
     * Resume cómo se reduce una variable partiendo de su línea fuente y de
     * los valores que el propio optimizador calculó para su cadena. El
     * resultado es corto y no menciona cuádruplos ni iteraciones.
     */
    public String obtenerResumenDe(String variable, String lineaFuente) {
        if (variable == null || variable.isEmpty()) {
            return "";
        }

        Map<String, DatoCadena> datos = construirDatosCadena(variable);

        if (!datos.containsKey(variable)) {
            return "";
        }

        Set<String> cadena = new LinkedHashSet<>();
        recolectarCadena(variable, datos, cadena);

        String cabecera = lineaFuente == null ? "" : lineaFuente.trim();
        StringBuilder sb = new StringBuilder();
        sb.append(cabecera.isEmpty() ? variable + " = ..." : cabecera)
                .append('\n');

        List<RenglonResumen> renglones = new ArrayList<>();

        List<String> constantes = new ArrayList<>();

        for (String nombre : cadena) {
            DatoCadena d = datos.get(nombre);

            if (!esTemporal(nombre) && !nombre.equals(variable)
                    && d != null && d.valor != null) {
                constantes.add(nombre + " = " + d.valor);
            }
        }

        if (!constantes.isEmpty()) {
            renglones.add(new RenglonResumen(
                    "Valores conocidos: " + String.join(", ", constantes),
                    null));
        }

        Set<String> repetidas = new LinkedHashSet<>();
        Set<String> sustituirCse = new HashSet<>();

        for (Map.Entry<String, String> e : renombres.entrySet()) {
            String viejo = e.getKey();
            String nuevo = e.getValue();

            if (!cadena.contains(viejo) || !cadena.contains(nuevo)) {
                continue;
            }

            DatoCadena dv = datos.get(viejo);
            DatoCadena dn = datos.get(nuevo);

            sustituirCse.add(viejo);
            sustituirCse.add(nuevo);

            if (dv != null) {
                repetidas.add(dv.expresion);
            }
            if (dn != null) {
                repetidas.add(dn.expresion);
            }
        }

        Set<String> visitados = new HashSet<>();
        String expresionCse = renderizar(variable, datos, sustituirCse,
                visitados);

        if (!repetidas.isEmpty()) {
            String titulo = "Subexpresión repetida: "
                    + String.join(" = ", repetidas)
                    + "  ->  se calcula una sola vez";
            renglones.add(new RenglonResumen(titulo,
                    variable + " = " + expresionCse));
        } else {
            renglones.add(new RenglonResumen(null,
                    variable + " = " + expresionCse));
        }

        Set<String> sustituirPlegado = new HashSet<>(sustituirCse);
        List<String> plegados = new ArrayList<>();

        for (String nombre : visitados) {
            DatoCadena d = datos.get(nombre);

            if (d == null || d.valor == null) {
                continue;
            }

            if (!d.op.equals("*") && !d.op.equals("/")) {
                continue;
            }

            String izq = renderizar(d.arg1, datos, sustituirCse, null);
            String der = renderizar(d.arg2, datos, sustituirCse, null);
            plegados.add(izq + " " + d.op + " " + der + " = " + d.valor);
            sustituirPlegado.add(nombre);
        }

        String expresionPlegada = renderizar(variable, datos,
                sustituirPlegado, null);

        if (!expresionPlegada.equals(expresionCse)) {
            String titulo = plegados.isEmpty() ? null
                    : "Plegado: " + String.join(", ", plegados);
            renglones.add(new RenglonResumen(titulo,
                    variable + " = " + expresionPlegada));
        }

        DatoCadena datoFinal = datos.get(variable);

        if (datoFinal.valor != null) {
            renglones.add(new RenglonResumen("Resultado",
                    variable + " = " + datoFinal.valor));
        }

        int numero = 1;

        for (RenglonResumen r : renglones) {
            sb.append('\n').append(numero++).append(") ");

            if (r.titulo != null) {
                sb.append(r.titulo);
            }
            if (r.detalle != null) {
                if (r.titulo != null) {
                    sb.append('\n').append("   ");
                }
                sb.append(r.detalle);
            }
            sb.append('\n');
        }

        return sb.toString();
    }

    /**
     * Construye la información simbólica de los cuádruplos originales que
     * preceden a la definición de la variable.
     */
    private Map<String, DatoCadena> construirDatosCadena(String variable) {
        Map<String, DatoCadena> datos = new LinkedHashMap<>();
        int limite = -1;

        for (int i = 0; i < original.size(); i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = original.get(i);

            if (c.resultado.equals(variable)) {
                limite = i;
                break;
            }
        }

        if (limite < 0) {
            return datos;
        }

        for (int i = 0; i <= limite; i++) {
            GeneradorCodigoIntermedio.Cuadruplo c = original.get(i);

            if (esEtiqueta(c.op) || c.op.equals("imprimir")
                    || c.op.equals("leer") || c.op.equals("irA")
                    || c.op.equals("siFalso")) {
                continue;
            }

            String expresion;
            Integer valor = null;

            if (c.op.equals("=")) {
                expresion = c.arg1;
                valor = valorDe(c.arg1, datos);

            } else if (esOperadorPlegable(c.op)) {
                expresion = c.arg1 + " " + c.op + " " + c.arg2;
                Integer izq = valorDe(c.arg1, datos);
                Integer der = valorDe(c.arg2, datos);

                if (izq != null && der != null) {
                    String resultado = plegarOperacion(c.op, izq, der);

                    if (resultado != null) {
                        valor = Integer.valueOf(resultado);
                    }
                }
            } else {
                continue;
            }

            datos.put(c.resultado,
                    new DatoCadena(c.op, c.arg1, c.arg2, expresion, valor));
        }

        return datos;
    }

    /** Valor entero de un literal o de un nombre ya calculado. */
    private Integer valorDe(String nombre, Map<String, DatoCadena> datos) {
        if (esLiteralEntero(nombre)) {
            return Integer.valueOf(nombre);
        }

        DatoCadena d = datos.get(nombre);
        return d == null ? null : d.valor;
    }

    /** Añade a {@code cadena} los nombres que alimentan a otro nombre. */
    private void recolectarCadena(String nombre,
            Map<String, DatoCadena> datos, Set<String> cadena) {

        if (nombre == null || !datos.containsKey(nombre)
                || !cadena.add(nombre)) {
            return;
        }

        DatoCadena d = datos.get(nombre);
        recolectarCadena(d.arg1, datos, cadena);
        recolectarCadena(d.arg2, datos, cadena);
    }

    /** Renderiza la cadena como expresión infija, sustituyendo nombres. */
    private String renderizar(String nombre, Map<String, DatoCadena> datos,
            Set<String> sustituir, Set<String> visitados) {
        return renderizar(nombre, datos, sustituir, visitados, 0);
    }

    /** Implementación recursiva de {@link #renderizar}. */
    private String renderizar(String nombre, Map<String, DatoCadena> datos,
            Set<String> sustituir, Set<String> visitados,
            int prioridadPadre) {

        if (visitados != null) {
            visitados.add(nombre);
        }

        DatoCadena d = datos.get(nombre);

        if (d == null) {
            return nombre;
        }

        if (sustituir.contains(nombre) && d.valor != null) {
            return String.valueOf(d.valor);
        }

        if (d.op.equals("=")) {
            return renderizar(d.arg1, datos, sustituir, visitados,
                    prioridadPadre);
        }

        if (esOperadorPlegable(d.op)) {
            int prioridad = prioridadOperador(d.op);
            String izq = renderizar(d.arg1, datos, sustituir, visitados,
                    prioridad);
            String der = renderizar(d.arg2, datos, sustituir, visitados,
                    prioridad + 1);
            String texto = izq + " " + d.op + " " + der;
            return prioridad < prioridadPadre ? "(" + texto + ")" : texto;
        }

        return d.expresion;
    }

    /** Prioridad de los operadores para escribir menos paréntesis. */
    private int prioridadOperador(String op) {
        if (op.equals("+") || op.equals("-") || op.equals("==")
                || op.equals("!=")) {
            return 1;
        }
        if (op.equals("<") || op.equals(">") || op.equals("<=")
                || op.equals(">=")) {
            return 2;
        }
        return 3;
    }

    /** Incluye alias introducidos por CSE para no perder pasos de la traza. */
    private Set<String> expandirConRenombres(Set<String> nombres) {
        Set<String> expandidos = new HashSet<>(nombres);
        boolean cambio;

        do {
            cambio = false;

            for (Map.Entry<String, String> e : renombres.entrySet()) {
                if (expandidos.contains(e.getKey())
                        && expandidos.add(e.getValue())) {
                    cambio = true;
                }
                if (expandidos.contains(e.getValue())
                        && expandidos.add(e.getKey())) {
                    cambio = true;
                }
            }
        } while (cambio);

        return expandidos;
    }

    /** Indica si una línea de la traza menciona alguno de los nombres dados. */
    private boolean mencionaAlgunNombre(String texto, Set<String> nombres) {
        if (nombres.isEmpty()) {
            return false;
        }

        String[] tokens = texto.split("[^A-Za-z0-9_]+");

        for (String token : tokens) {
            if (nombres.contains(token)) {
                return true;
            }
        }

        return false;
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

            String antes = textoCuadruplo(c);

            c.op = "=";
            c.arg1 = valor;
            c.arg2 = "_";
            cambio = true;

            registrar("Plegado de constantes",
                    antes + "  ->  " + textoCuadruplo(c));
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
            String antes = textoCuadruplo(c);
            c.arg1 = constantes.get(c.arg1);
            registrar("Propagación de constantes",
                    antes + "  ->  " + textoCuadruplo(c));
            return true;
        }

        return false;
    }

    /** Sustituye el segundo operando por su valor conocido, si lo hay. */
    private boolean reemplazarArg2(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> constantes) {

        if (constantes.containsKey(c.arg2)) {
            String antes = textoCuadruplo(c);
            c.arg2 = constantes.get(c.arg2);
            registrar("Propagación de constantes",
                    antes + "  ->  " + textoCuadruplo(c));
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
                    String antes = textoCuadruplo(c);
                    String viejo = c.resultado;
                    String nuevo = existente.temporal;

                    renombrar(lista, i + 1, viejo, nuevo);
                    renombres.put(viejo, nuevo);
                    lista.remove(i);
                    i--;
                    cambio = true;

                    registrar("Subexpresión común", antes
                            + "  ->  eliminado; usos de "
                            + viejo + " -> " + nuevo);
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

        String original = c.arg1;
        String destino = copias.get(original);

        if (destino == null || destino.equals(original)) {
            return false;
        }

        String antes = textoCuadruplo(c);
        c.arg1 = destino;
        sustituidas.add(original);
        registrar("Propagación de copias",
                antes + "  ->  " + textoCuadruplo(c));
        return true;
    }

    /** Sustituye el segundo operando por el destino de su copia, si hay una. */
    private boolean reemplazarCopiaArg2(GeneradorCodigoIntermedio.Cuadruplo c,
            Map<String, String> copias, Set<String> sustituidas) {

        String original = c.arg2;
        String destino = copias.get(original);

        if (destino == null || destino.equals(original)) {
            return false;
        }

        String antes = textoCuadruplo(c);
        c.arg2 = destino;
        sustituidas.add(original);
        registrar("Propagación de copias",
                antes + "  ->  " + textoCuadruplo(c));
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

            String antes = textoCuadruplo(c);
            lista.remove(i);
            cambio = true;
            registrar("Propagación de copias",
                    antes + "  ->  copia eliminada");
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
     * valor nunca leído después. Nunca se eliminan imprimir, leer, saltos ni
     * etiquetas. Al terminar se reenumeran las etiquetas y sus referencias.
     *
     * @param lista cuádruplos a transformar (se modifican en sitio)
     * @return true si se eliminó algún cuádruplo o se renumeró alguna etiqueta
     */
    private boolean eliminarCodigoMuerto(
            List<GeneradorCodigoIntermedio.Cuadruplo> lista) {

        boolean cambio = false;
        boolean haySaltoAtras = contieneSaltoAtras(lista);

        for (int i = lista.size() - 1; i >= 0; i--) {
            GeneradorCodigoIntermedio.Cuadruplo c = lista.get(i);

            if (!esEliminable(c)
                    || seUsaDespues(c.resultado, lista, i, haySaltoAtras)) {
                continue;
            }

            String antes = textoCuadruplo(c);
            lista.remove(i);
            cambio = true;
            registrar("Código muerto", antes + "  ->  eliminado");
        }

        if (renumerarEtiquetas(lista)) {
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
                    String anterior = c.op;
                    c.op = nueva;
                    cambio = true;
                    registrar("Código muerto",
                            "etiqueta " + anterior + " -> " + nueva);
                }
            }

            if (c.op.equals("siFalso") || c.op.equals("irA")) {
                String nueva = mapa.get(c.resultado);

                if (nueva != null && !nueva.equals(c.resultado)) {
                    String anterior = c.resultado;
                    c.resultado = nueva;
                    cambio = true;
                    registrar("Código muerto",
                            "salto a " + anterior + " -> " + nueva);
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

        String antes = textoCuadruplo(c);

        c.op = "=";
        c.arg1 = valor;
        c.arg2 = "_";
        registrar("Mirilla algebraica", antes + "  ->  " + textoCuadruplo(c));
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

        String antes = textoCuadruplo(siguiente);
        siguiente.arg1 = actual.arg1;
        registrar("Mirilla (carga redundante)",
                antes + "  ->  " + textoCuadruplo(siguiente)
                        + "  [usando " + textoCuadruplo(actual) + "]");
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
                registrar("Mirilla (salto)",
                        textoCuadruplo(c) + "  ->  eliminado");
                continue;
            }

            String destino = seguirSaltos(c.resultado, pos, lista, posiciones);

            if (!destino.equals(c.resultado)) {
                String anterior = c.resultado;
                c.resultado = destino;
                cambio = true;
                registrar("Mirilla (salto)",
                        textoCuadruplo(c) + "  [destino " + anterior
                                + " -> " + destino + "]");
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
}
