package symboltable;

import java.util.HashMap;
import java.util.Map;

public class Scope {
    private final String name;
    private final String scopeType;
    private final Scope parent;
    private final Map<String, Symbol> symbols;

    public Scope(String name, String scopeType, Scope parent) {
        this.name = name;
        this.scopeType = scopeType;
        this.parent = parent;
        this.symbols = new HashMap<>();
    }

    public String getName() {
        return name;
    }

    public String getScopeType() {
        return scopeType;
    }

    public Scope getParent() {
        return parent;
    }

    public boolean define(Symbol symbol) {
        Symbol existing = resolveLocal(symbol.getName());
        if (existing != null) {
            System.err.printf("Semantic Error [Line: %d, Col: %d]: Variable '%s' already defined in scope '%s' [Line: %d, Col: %d]%n",
                    symbol.getLine(), symbol.getColumn(), symbol.getName(),
                    name, existing.getLine(), existing.getColumn());
            return false;
        }
        symbols.put(symbol.getName(), symbol);
        return true;
    }

    public Symbol resolve(String name) {
        Symbol symbol = symbols.get(name);
        if (symbol != null) {
            return symbol;
        }
        if (parent != null) {
            return parent.resolve(name);
        }
        return null;
    }

    public Symbol resolveLocal(String name) {
        return symbols.get(name);
    }

    public Map<String, Symbol> getSymbols() {
        return symbols;
    }

    @Override
    public String toString() {
        return String.format("Scope{name='%s', type='%s', symbolCount=%d}",
                name, scopeType, symbols.size());
    }
}
