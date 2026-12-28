package org.nmox.studio.application;

import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Which window ids reach {@code WindowManager.findTopComponent}, read from
 * compiled classes for {@link NamesAsStringsGateTest}.
 *
 * <p>An id is read when it is a constant handed over in the call, or when
 * it is a parameter of the method around the call and every call of THAT
 * method hands over a constant, however many methods pass it on. Anything
 * else (a table, a field, a listener that kept the id, a choice between
 * two constants, a method reference) is counted as unread and never passed
 * by in silence.
 */
final class WindowLookups {

    private static final String LOOKUP = "findTopComponent";
    private static final String TEXT = "text:";
    private static final String PARAMETER = "parameter:";
    /** A number, a local variable or {@code this}: no id, and it keeps its place among the arguments. */
    private static final String OTHER = "other";
    /** Before the name of a static field that was loaded in front of the arguments. */
    static final String FIELD = "field:";

    /** A call, by the class its source is named after, with what was loaded just before it, in order. */
    private record Call(String outer, String from, String to, String name, List<String> arguments) {
    }

    private final List<Call> calls = new ArrayList<>();
    /** Methods that something refers to without calling them: a lambda's body, a method reference. */
    private final Set<String> handled = new HashSet<>();
    /** Method to how many parameters it has. */
    private final Map<String, Integer> parameters = new TreeMap<>();
    private final Map<String, Set<String>> ids = new TreeMap<>();
    private final Map<String, List<String>> unread = new TreeMap<>();

    void read(ClassModel model, String outer) {
        String type = model.thisClass().asInternalName();
        for (MethodModel method : model.methods()) {
            String from = type + "." + method.methodName().stringValue() + method.methodType().stringValue();
            Map<Integer, Integer> slots = new TreeMap<>();
            int slot = method.flags().has(AccessFlag.STATIC) ? 0 : 1;
            List<ClassDesc> declared = method.methodTypeSymbol().parameterList();
            for (int i = 0; i < declared.size(); i++) {
                slots.put(slot, i);
                slot += TypeKind.from(declared.get(i)).slotSize();
            }
            parameters.put(from, declared.size());
            method.code().ifPresent(code -> {
                for (CodeElement element : code) {
                    if (element instanceof StoreInstruction store) {
                        slots.remove(store.slot()); // a parameter that is written to is no longer what was handed in
                    }
                }
                List<String> loaded = new ArrayList<>();
                for (CodeElement element : code) {
                    if (element instanceof PseudoInstruction && !(element instanceof LabelTarget)) {
                        continue; // a line number between an argument and the call
                    }
                    if (element instanceof ConstantInstruction constant) {
                        loaded.add(constant.constantValue() instanceof String text ? TEXT + text : OTHER);
                    } else if (element instanceof LoadInstruction load) {
                        loaded.add(slots.containsKey(load.slot()) ? PARAMETER + slots.get(load.slot()) : OTHER);
                    } else if (element instanceof FieldInstruction field && field.opcode() == java.lang.classfile.Opcode.GETSTATIC) {
                        loaded.add(FIELD + field.name().stringValue());
                    } else {
                        if (element instanceof InvokeInstruction call) {
                            calls.add(new Call(outer, from, call.owner().asInternalName() + "." + call.name().stringValue()
                                    + call.type().stringValue(), call.name().stringValue(), List.copyOf(loaded)));
                        } else if (element instanceof InvokeDynamicInstruction dynamic) {
                            for (ConstantDesc argument : dynamic.bootstrapArgs()) {
                                if (argument instanceof DirectMethodHandleDesc handle) {
                                    refer(outer, from, handle);
                                }
                            }
                        }
                        // a call's result, or a place code jumps to: what was loaded before it is not known to be there still
                        loaded.clear();
                    }
                }
            });
        }
    }

    private void refer(String outer, String from, DirectMethodHandleDesc handle) {
        String owner = handle.owner().descriptorString();
        handled.add(owner.substring(1, owner.length() - 1) + "." + handle.methodName() + handle.lookupDescriptor());
        if (LOOKUP.equals(handle.methodName())) {
            unread.computeIfAbsent(outer, k -> new ArrayList<>()).add(from + " refers to it");
        }
    }

    /** Follows each lookup's id back to a constant, through the methods that pass it on. Once, after the last class. */
    void resolve() {
        for (Call call : calls) {
            if (LOOKUP.equals(call.name())) {
                follow(call, 0, Set.of());
            }
        }
    }

    private void follow(Call call, int fromEnd, Set<String> path) {
        String id = argument(call.arguments(), fromEnd);
        if (isText(id)) {
            ids.computeIfAbsent(text(id), k -> new TreeSet<>()).add(call.outer());
            return;
        }
        if (id != null && id.startsWith(PARAMETER) && !handled.contains(call.from())
                && !path.contains(call.from())) {
            Set<String> longer = new HashSet<>(path);
            longer.add(call.from());
            int after = parameters.get(call.from()) - 1 - Integer.parseInt(id.substring(PARAMETER.length()));
            List<Call> callers = calls.stream().filter(c -> c.to().equals(call.from())).toList();
            callers.forEach(caller -> follow(caller, after, longer));
            if (!callers.isEmpty()) {
                return;
            }
        }
        unread.computeIfAbsent(call.outer(), k -> new ArrayList<>()).add(call.from());
    }

    /** What the calls of {@code method} in one source file were handed, as far as it was loaded just before each. */
    List<List<String>> calls(String outer, String method) {
        return calls.stream().filter(c -> c.outer().equals(outer) && c.name().equals(method)).map(Call::arguments).toList();
    }

    /** The argument with {@code fromEnd} others behind it, or null when it was not loaded just before the call. */
    static String argument(List<String> arguments, int fromEnd) {
        return arguments.size() > fromEnd ? arguments.get(arguments.size() - 1 - fromEnd) : null;
    }

    static boolean isText(String argument) {
        return argument != null && argument.startsWith(TEXT);
    }

    static String text(String argument) {
        return argument.substring(TEXT.length());
    }

    /** Window id to the classes that hand it over. */
    Map<String, Set<String>> ids() {
        return ids;
    }

    /** Class to its lookups whose id could not be read, by the method each is in. */
    Map<String, List<String>> unread() {
        return unread;
    }
}
