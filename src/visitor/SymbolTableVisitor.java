package visitor;

import ast.*;
import symboltable.SymbolTable;

import java.util.List;

public class SymbolTableVisitor implements ASTVisitor<Void> {
    private final SymbolTable symbolTable;

    private static final List<String> JINJA_KEYWORDS = List.of(
            "if", "else", "elif", "for", "in", "endfor", "endif",
            "set", "not", "and", "or", "true", "false", "none",
            "is", "undefined"
    );

    public SymbolTableVisitor(SymbolTable symbolTable) {
        this.symbolTable = symbolTable;
    }

    private void extractAndResolveVariables(String expr, int line, int column) {
        if (expr == null || expr.isBlank()) return;

        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < expr.length(); i++) {
            char c = expr.charAt(i);

            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                processToken(current.toString(), line, column);
                current.setLength(0);
                continue;
            }
            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                processToken(current.toString(), line, column);
                current.setLength(0);
                continue;
            }

            if (inSingleQuote || inDoubleQuote) continue;

            if (Character.isLetterOrDigit(c) || c == '_') {
                current.append(c);
            } else if (c == '.') {
                current.append(c);
            } else {
                processToken(current.toString(), line, column);
                current.setLength(0);
            }
        }
        if (!inSingleQuote && !inDoubleQuote) {
            processToken(current.toString(), line, column);
        }
    }

    private void processToken(String token, int line, int column) {
        if (token.isEmpty() || JINJA_KEYWORDS.contains(token)) return;

        if (Character.isDigit(token.charAt(0))) return;

        String rootVar = token.contains(".") ? token.substring(0, token.indexOf('.')) : token;

        if (JINJA_KEYWORDS.contains(rootVar)) return;

        if (symbolTable.resolve(rootVar) == null) {
            System.err.printf("Semantic Warning [Line: %d, Col: %d]: Variable '%s' used but not defined in current scope%n",
                    line, column, rootVar);
        }
    }

    @Override
    public Void visitDocumentNode(DocumentNode node) {
        if (node.getPythonProgram() != null) {
            node.getPythonProgram().accept(this);
        }
        for (ElementNode element : node.getElements()) {
            element.accept(this);
        }
        return null;
    }

    @Override
    public Void visitHtmlElementNode(HtmlElementNode node) {
        for (AttributeNode attr : node.getAttributes()) {
            attr.accept(this);
        }
        for (ElementNode child : node.getChildren()) {
            child.accept(this);
        }
        return null;
    }

    @Override
    public Void visitTextNode(TextNode node) {
        return null;
    }

    @Override
    public Void visitAttributeNode(AttributeNode node) {
        return null;
    }

    @Override
    public Void visitJinjaExpressionNode(JinjaExpressionNode node) {
        String expr = node.getExpression();
        if (expr != null && !expr.isEmpty()) {
            extractAndResolveVariables(expr, node.getLine(), node.getColumn());
        }
        return null;
    }

    @Override
    public Void visitJinjaFilterNode(JinjaFilterNode node) {
        return null;
    }

    @Override
    public Void visitJinjaIfBlockNode(JinjaIfBlockNode node) {
        extractAndResolveVariables(node.getCondition(), node.getLine(), node.getColumn());

        symbolTable.enterScope("if@" + node.getLine(), "block");
        for (ElementNode element : node.getThenBody()) {
            element.accept(this);
        }
        symbolTable.exitScope();

        for (JinjaElifBlockNode elif : node.getElifBlocks()) {
            elif.accept(this);
        }

        if (node.getElseBody() != null && !node.getElseBody().isEmpty()) {
            symbolTable.enterScope("else@" + node.getLine(), "block");
            for (ElementNode element : node.getElseBody()) {
                element.accept(this);
            }
            symbolTable.exitScope();
        }
        return null;
    }

    @Override
    public Void visitJinjaElifBlockNode(JinjaElifBlockNode node) {
        extractAndResolveVariables(node.getCondition(), node.getLine(), node.getColumn());

        symbolTable.enterScope("elif@" + node.getLine(), "block");
        for (ElementNode element : node.getBody()) {
            element.accept(this);
        }
        symbolTable.exitScope();
        return null;
    }

    @Override
    public Void visitJinjaForBlockNode(JinjaForBlockNode node) {
        extractAndResolveVariables(node.getIterable(), node.getLine(), node.getColumn());

        symbolTable.enterScope("for@" + node.getLine(), "block");
        symbolTable.define(node.getVariable(), "jinja-loop-var", "unknown", node.getLine(), node.getColumn());
        for (ElementNode element : node.getBody()) {
            element.accept(this);
        }
        symbolTable.exitScope();
        return null;
    }

    @Override
    public Void visitJinjaSetBlockNode(JinjaSetBlockNode node) {
        symbolTable.define(node.getVariable(), "jinja-set-var", "unknown", node.getLine(), node.getColumn());
        extractAndResolveVariables(node.getValue(), node.getLine(), node.getColumn());
        return null;
    }

    @Override
    public Void visitPythonProgramNode(PythonProgramNode node) {
        for (StatementNode stmt : node.getStatements()) {
            stmt.accept(this);
        }
        return null;
    }

    @Override
    public Void visitImportStatementNode(ImportStatementNode node) {
        for (ImportAliasNode importAlias : node.getImports()) {
            String name = importAlias.getAlias() != null ? importAlias.getAlias() : importAlias.getName();
            symbolTable.define(name, "imported", "module", importAlias.getLine(), importAlias.getColumn());
        }
        return null;
    }

    @Override
    public Void visitImportAliasNode(ImportAliasNode node) {
        return null;
    }

    @Override
    public Void visitAssignmentNode(AssignmentNode node) {
        String dataType = inferType(node.getValue());
        symbolTable.define(node.getVariable(), "variable", dataType, node.getLine(), node.getColumn());
        if (node.getValue() != null) {
            node.getValue().accept(this);
        }
        return null;
    }

    @Override
    public Void visitFunctionDefNode(FunctionDefNode node) {
        symbolTable.define(node.getName(), "function", "function", node.getLine(), node.getColumn());

        symbolTable.enterScope(node.getName(), "function");

        for (ParameterNode param : node.getParameters()) {
            param.accept(this);
        }

        for (StatementNode stmt : node.getBody()) {
            stmt.accept(this);
        }

        symbolTable.exitScope();

        return null;
    }

    @Override
    public Void visitParameterNode(ParameterNode node) {
        String dataType = node.getDefaultValue() != null ? inferType(node.getDefaultValue()) : "unknown";
        symbolTable.define(node.getName(), "parameter", dataType, node.getLine(), node.getColumn());
        return null;
    }

    @Override
    public Void visitDecoratorNode(DecoratorNode node) {
        return null;
    }

    @Override
    public Void visitIfStatementNode(IfStatementNode node) {
        for (StatementNode stmt : node.getThenBody()) {
            stmt.accept(this);
        }
        for (ElifNode elif : node.getElifBlocks()) {
            elif.accept(this);
        }
        if (node.getElseBody() != null) {
            for (StatementNode stmt : node.getElseBody()) {
                stmt.accept(this);
            }
        }
        return null;
    }

    @Override
    public Void visitElifNode(ElifNode node) {
        for (StatementNode stmt : node.getBody()) {
            stmt.accept(this);
        }
        return null;
    }

    @Override
    public Void visitReturnStatementNode(ReturnStatementNode node) {
        if (node.getValue() != null) {
            node.getValue().accept(this);
        }
        return null;
    }

    @Override
    public Void visitExpressionStatementNode(ExpressionStatementNode node) {
        if (node.getExpression() != null) {
            node.getExpression().accept(this);
        }
        return null;
    }

    @Override
    public Void visitLiteralNode(LiteralNode node) {
        return null;
    }

    @Override
    public Void visitVariableNode(VariableNode node) {
        if (symbolTable.resolve(node.getName()) == null) {
            System.err.printf("Semantic Error [Line: %d, Col: %d]: Variable '%s' is not defined%n",
                    node.getLine(), node.getColumn(), node.getName());
        }
        return null;
    }

    @Override
    public Void visitBinaryOpNode(BinaryOpNode node) {
        if (node.getLeft() != null) {
            node.getLeft().accept(this);
        }
        if (node.getRight() != null) {
            node.getRight().accept(this);
        }
        return null;
    }

    @Override
    public Void visitFunctionCallNode(FunctionCallNode node) {
        for (ExpressionNode arg : node.getArguments()) {
            arg.accept(this);
        }
        for (KeywordArgumentNode kwarg : node.getKeywordArguments()) {
            kwarg.accept(this);
        }
        return null;
    }

    @Override
    public Void visitKeywordArgumentNode(KeywordArgumentNode node) {
        if (node.getValue() != null) {
            node.getValue().accept(this);
        }
        return null;
    }

    @Override
    public Void visitListNode(ListNode node) {
        for (ExpressionNode element : node.getElements()) {
            element.accept(this);
        }
        return null;
    }

    @Override
    public Void visitDictNode(DictNode node) {
        for (DictItemNode item : node.getItems()) {
            item.accept(this);
        }
        return null;
    }

    @Override
    public Void visitDictItemNode(DictItemNode node) {
        if (node.getKey() != null) {
            node.getKey().accept(this);
        }
        if (node.getValue() != null) {
            node.getValue().accept(this);
        }
        return null;
    }

    @Override
    public Void visitCssRule(CssRuleNode node) {
        return null;
    }

    @Override
    public Void visitCssDeclaration(CssDeclarationNode node) {
        return null;
    }

    @Override
    public Void visitStyleElement(StyleElementNode node) {
        return null;
    }

    private String inferType(ExpressionNode expr) {
        if (expr instanceof LiteralNode) {
            return ((LiteralNode) expr).getType();
        } else if (expr instanceof ListNode) {
            return "list";
        } else if (expr instanceof DictNode) {
            return "dict";
        } else if (expr instanceof FunctionCallNode) {
            return "return_value";
        } else if (expr instanceof VariableNode) {
            String varName = ((VariableNode) expr).getName();
            symboltable.Symbol sym = symbolTable.resolve(varName);
            if (sym != null) {
                return sym.getDataType();
            }
            return "unknown";
        } else if (expr instanceof BinaryOpNode) {
            BinaryOpNode binOp = (BinaryOpNode) expr;
            String leftType = binOp.getLeft() != null ? inferType(binOp.getLeft()) : "unknown";
            String rightType = binOp.getRight() != null ? inferType(binOp.getRight()) : "unknown";
            if ("int".equals(leftType) && "int".equals(rightType)) return "int";
            if ("int".equals(leftType) || "int".equals(rightType) ||
                "float".equals(leftType) || "float".equals(rightType)) return "float";
            return "unknown";
        }
        return "unknown";
    }
}
