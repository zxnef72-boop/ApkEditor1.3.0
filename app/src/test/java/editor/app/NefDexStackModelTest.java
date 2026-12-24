import editor.app.NefDex;
import editor.app.NefDexStack;
import editor.app.NefDexStack.*;

public class NefDexStackModelTest {

  static int passed;
  static int failed;

  static void check(String name, boolean result) {
    if (result) {
      passed++;
      System.out.println("[PASS] " + name);
    } else {
      failed++;
      System.out.println("[FAIL] " + name);
    }
  }

  static void expectError(String name, Runnable action) {
    try {
      action.run();
      check(name, false);
    } catch (Exception expected) {
      check(name, true);
    }
  }

  public static void main(String[] args) throws Exception {

    check("INT width",
        NefDexStack.parseFieldDescriptor("I").width == 1);

    check("LONG width",
        NefDexStack.parseFieldDescriptor("J").width == 2);

    check("DOUBLE width",
        NefDexStack.parseFieldDescriptor("D").width == 2);

    check("Object descriptor",
        NefDexStack.parseFieldDescriptor(
            "Ljava/lang/String;").kind == Kind.REFERENCE);

    check("Array descriptor",
        NefDexStack.parseFieldDescriptor("[[I").kind ==
            Kind.REFERENCE);

    MethodDescriptor method =
        NefDexStack.parseMethodDescriptor(
            "(Ljava/lang/String;JD[I)Ljava/lang/Object;");

    check("Method parameter count",
        method.parameters.size() == 4);

    check("Method parameter slots",
        method.parameterSlots() == 6);

    check("Method return type",
        method.returnType.descriptor.equals(
            "Ljava/lang/Object;"));

    Frame frame = new Frame(3);
    frame.push(Value.of(Kind.LONG));
    frame.push(Value.of(Kind.INT));

    check("Frame slot count",
        frame.slotCount() == 3);

    check("Frame value count",
        frame.valueCount() == 2);

    check("Frame copy",
        frame.copy().values().equals(frame.values()));

    Frame a = new Frame(2);
    Frame b = new Frame(2);

    a.push(Value.nullValue());
    b.push(Value.reference("Ljava/lang/String;"));

    check("NULL + REFERENCE merge",
        a.mergeFrom(b) &&
        a.peek().kind == Kind.REFERENCE);

    Frame c = new Frame(2);
    Frame d = new Frame(2);

    c.push(Value.of(Kind.INT));
    d.push(Value.of(Kind.FLOAT));

    expectError("Reject INT + FLOAT merge", () -> {
      try {
        c.mergeFrom(d);
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });

    expectError("Reject stack overflow", () -> {
      try {
        Frame f = new Frame(1);
        f.push(Value.of(Kind.LONG));
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });

    expectError("Reject stack underflow", () -> {
      try {
        new Frame(2).pop();
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });

    expectError("Reject invalid descriptor", () -> {
      try {
        NefDexStack.parseMethodDescriptor("(Ljava/lang/String;)Q");
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });


    // Frame.clear() must clear only the operand stack.
    Frame clearFrame = new Frame(4, 2);
    clearFrame.storeLocal(0, Value.of(Kind.INT));
    clearFrame.push(Value.of(Kind.INT));
    clearFrame.clear();

    check("Clear preserves locals",
        clearFrame.valueCount() == 0 &&
        clearFrame.localValues().get(0).kind == Kind.INT);

    // Frame.copy() must preserve category-2 local pairs.
    Frame wideCopySource = new Frame(4, 3);
    wideCopySource.storeLocal(0, Value.of(Kind.LONG));
    Frame wideCopy = wideCopySource.copy();

    check("Copy preserves wide locals",
        wideCopy.localValues().get(0).kind == Kind.LONG &&
        wideCopy.localValues().get(1).kind == Kind.WIDE_TAIL);

    // Writing into the second slot invalidates the previous wide value.
    Frame overlapTail = new Frame(4, 3);
    overlapTail.storeLocal(0, Value.of(Kind.LONG));
    overlapTail.storeLocal(1, Value.of(Kind.INT));

    check("Overwrite wide tail invalidates old head",
        overlapTail.localValues().get(0).kind == Kind.TOP &&
        overlapTail.localValues().get(1).kind == Kind.INT);

    // Replacing a wide head must also clear its old tail.
    Frame overlapHead = new Frame(4, 3);
    overlapHead.storeLocal(0, Value.of(Kind.DOUBLE));
    overlapHead.storeLocal(0, Value.of(Kind.INT));

    check("Overwrite wide head clears old tail",
        overlapHead.localValues().get(0).kind == Kind.INT &&
        overlapHead.localValues().get(1).kind == Kind.TOP);

    // A wide value present on only one incoming path must become TOP.
    Frame mergeWide = new Frame(4, 3);
    Frame mergeNarrow = new Frame(4, 3);
    mergeWide.storeLocal(0, Value.of(Kind.LONG));
    mergeNarrow.storeLocal(0, Value.of(Kind.INT));

    boolean wideMergeChanged = mergeWide.mergeFrom(mergeNarrow);

    check("Merge invalidates incompatible wide local",
        wideMergeChanged &&
        mergeWide.localValues().get(0).kind == Kind.TOP &&
        mergeWide.localValues().get(1).kind == Kind.TOP);

    // Identical wide values on both paths must remain valid.
    Frame sameWideA = new Frame(4, 3);
    Frame sameWideB = new Frame(4, 3);
    sameWideA.storeLocal(1, Value.of(Kind.DOUBLE));
    sameWideB.storeLocal(1, Value.of(Kind.DOUBLE));

    boolean sameWideChanged = sameWideA.mergeFrom(sameWideB);

    check("Merge preserves matching wide locals",
        !sameWideChanged &&
        sameWideA.localValues().get(1).kind == Kind.DOUBLE &&
        sameWideA.localValues().get(2).kind == Kind.WIDE_TAIL);


    NefDex.ClassInfo frameOwner = new NefDex.ClassInfo();
    frameOwner.name = "sample/Example";

    NefDex.Method instanceMethod = new NefDex.Method();
    instanceMethod.name = "work";
    instanceMethod.descriptor =
        "(IJDLjava/lang/String;)V";
    instanceMethod.maxStack = 8;
    instanceMethod.maxLocals = 7;

    Frame instanceFrame =
        NefDexStack.initialFrame(frameOwner, instanceMethod);

    check("Initial instance this",
        instanceFrame.localValues().get(0).kind ==
            Kind.REFERENCE &&
        "Lsample/Example;".equals(
            instanceFrame.localValues().get(0).descriptor));

    check("Initial instance parameters",
        instanceFrame.localValues().get(1).kind == Kind.INT &&
        instanceFrame.localValues().get(2).kind == Kind.LONG &&
        instanceFrame.localValues().get(3).kind == Kind.WIDE_TAIL &&
        instanceFrame.localValues().get(4).kind == Kind.DOUBLE &&
        instanceFrame.localValues().get(5).kind == Kind.WIDE_TAIL &&
        instanceFrame.localValues().get(6).kind == Kind.REFERENCE);

    NefDex.Method staticMethod = new NefDex.Method();
    staticMethod.accessFlags = 0x0008;
    staticMethod.name = "calculate";
    staticMethod.descriptor = "(JD)V";
    staticMethod.maxStack = 4;
    staticMethod.maxLocals = 4;

    Frame staticFrame =
        NefDexStack.initialFrame(frameOwner, staticMethod);

    check("Initial static parameters",
        staticFrame.localValues().get(0).kind == Kind.LONG &&
        staticFrame.localValues().get(1).kind == Kind.WIDE_TAIL &&
        staticFrame.localValues().get(2).kind == Kind.DOUBLE &&
        staticFrame.localValues().get(3).kind == Kind.WIDE_TAIL);

    NefDex.Method constructor = new NefDex.Method();
    constructor.name = "<init>";
    constructor.descriptor = "()V";
    constructor.maxStack = 2;
    constructor.maxLocals = 1;

    Frame constructorFrame =
        NefDexStack.initialFrame(frameOwner, constructor);

    Value constructorThis =
        constructorFrame.localValues().get(0);

    check("Initial constructor uninitialized this",
        constructorThis.kind == Kind.UNINITIALIZED &&
        constructorThis.allocationOffset == -1 &&
        "Lsample/Example;".equals(constructorThis.descriptor));

    expectError("Reject initial parameters beyond maxLocals", () -> {
      try {
        NefDex.Method tooSmall = new NefDex.Method();
        tooSmall.name = "tooSmall";
        tooSmall.descriptor = "(J)V";
        tooSmall.maxStack = 2;
        tooSmall.maxLocals = 2;

        NefDexStack.initialFrame(frameOwner, tooSmall);
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });

    System.out.println("\n========== STACK MODEL TEST ==========");
    System.out.println("PASSED : " + passed);
    System.out.println("FAILED : " + failed);

    if (failed != 0)
      throw new AssertionError("Stack model test gagal");
  }
}
