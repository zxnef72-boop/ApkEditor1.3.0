package editor.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class NefDexStack {

  private NefDexStack() {}

  public enum Kind {
    INT,
    FLOAT,
    LONG,
    DOUBLE,
    REFERENCE,
    NULL,
    UNINITIALIZED,
    RETURN_ADDRESS,
    TOP,
    WIDE_TAIL
  }

  public static final class Value {
    public final Kind kind;
    public final String descriptor;
    public final int allocationOffset;

    private Value(
        Kind kind,
        String descriptor,
        int allocationOffset) {
      this.kind = kind;
      this.descriptor = descriptor;
      this.allocationOffset = allocationOffset;
    }

    public static Value of(Kind kind) {
      return new Value(kind, null, -1);
    }

    public static Value reference(String descriptor) {
      return new Value(Kind.REFERENCE, descriptor, -1);
    }

    public static Value nullValue() {
      return of(Kind.NULL);
    }

    public static Value top() {
      return of(Kind.TOP);
    }

    public static Value wideTail() {
      return of(Kind.WIDE_TAIL);
    }

    public static Value uninitialized(
        String descriptor, int offset) {
      return new Value(
          Kind.UNINITIALIZED, descriptor, offset);
    }

    public int width() {
      return kind == Kind.LONG || kind == Kind.DOUBLE
          ? 2 : 1;
    }

    public boolean isReferenceLike() {
      return kind == Kind.REFERENCE ||
          kind == Kind.NULL ||
          kind == Kind.UNINITIALIZED;
    }

    @Override
    public boolean equals(Object other) {
      if (!(other instanceof Value))
        return false;

      Value v = (Value) other;

      return kind == v.kind &&
          equal(descriptor, v.descriptor) &&
          allocationOffset == v.allocationOffset;
    }

    @Override
    public int hashCode() {
      int result = kind.hashCode();
      result = 31 * result +
          (descriptor == null ? 0 : descriptor.hashCode());
      result = 31 * result + allocationOffset;
      return result;
    }

    @Override
    public String toString() {
      if (kind == Kind.UNINITIALIZED)
        return kind + "(" + descriptor + "@" +
            allocationOffset + ")";

      return descriptor == null
          ? kind.toString()
          : kind + "(" + descriptor + ")";
    }

    private static boolean equal(Object a, Object b) {
      return a == null ? b == null : a.equals(b);
    }
  }

  public static final class Frame {
    private final int maxStack;
    private final List<Value> stack = new ArrayList<>();
    private final List<Value> locals = new ArrayList<>();

    public Frame(int maxStack) {
      this(maxStack, 0);
    }

    public Frame(int maxStack, int maxLocals) {
      if (maxStack < 0 || maxLocals < 0)
        throw new IllegalArgumentException(
            "Ukuran frame tidak boleh negatif");

      this.maxStack = maxStack;

      for (int i = 0; i < maxLocals; i++)
        locals.add(Value.top());
    }

    private Frame(
        int maxStack,
        List<Value> stackValues,
        List<Value> localValues) {

      this.maxStack = maxStack;
      this.stack.addAll(stackValues);
      this.locals.addAll(localValues);
    }

    public void push(Value value) throws IOException {
      if (value == null ||
          value.kind == Kind.TOP ||
          value.kind == Kind.WIDE_TAIL) {
        throw new IOException("Nilai operand stack tidak valid");
      }

      if (slotCount() + value.width() > maxStack)
        throw new IOException(
            "Operand stack melampaui maxStack=" + maxStack);

      stack.add(value);
    }

    public Value pop() throws IOException {
      if (stack.isEmpty())
        throw new IOException("Operand stack underflow");

      return stack.remove(stack.size() - 1);
    }

    public Value peek() throws IOException {
      if (stack.isEmpty())
        throw new IOException("Operand stack kosong");

      return stack.get(stack.size() - 1);
    }

    public int valueCount() {
      return stack.size();
    }

    public int slotCount() {
      int count = 0;
      for (Value value : stack)
        count += value.width();
      return count;
    }

    public List<Value> values() {
      return Collections.unmodifiableList(stack);
    }

    public int maxLocals() {
      return locals.size();
    }

    public List<Value> localValues() {
      return Collections.unmodifiableList(locals);
    }

    public Value loadLocal(int index, Kind expected)
        throws IOException {

      checkLocalIndex(index);

      Value value = locals.get(index);

      if (value.kind != expected) {
        if (expected == Kind.REFERENCE &&
            (value.kind == Kind.NULL ||
             value.kind == Kind.UNINITIALIZED ||
             value.kind == Kind.RETURN_ADDRESS)) {
          return value;
        }

        throw new IOException(
            "Local " + index + " tidak berisi " +
            expected + ": " + value);
      }

      if (value.width() == 2) {
        if (index + 1 >= locals.size() ||
            locals.get(index + 1).kind != Kind.WIDE_TAIL) {
          throw new IOException(
              "Pasangan slot category-2 local rusak pada " +
              index);
        }
      }

      return value;
    }

    public void storeLocal(int index, Value value)
        throws IOException {

      if (value == null ||
          value.kind == Kind.TOP ||
          value.kind == Kind.WIDE_TAIL) {
        throw new IOException("Nilai local tidak valid");
      }

      checkLocalIndex(index);

      if (value.width() == 2)
        checkLocalIndex(index + 1);

      clearLocal(index);

      if (value.width() == 2)
        clearLocal(index + 1);

      locals.set(index, value);

      if (value.width() == 2)
        locals.set(index + 1, Value.wideTail());
    }

    public void incrementLocal(int index)
        throws IOException {
      loadLocal(index, Kind.INT);
    }

    private void checkLocalIndex(int index)
        throws IOException {
      if (index < 0 || index >= locals.size()) {
        throw new IOException(
            "Indeks local di luar maxLocals: index=" +
            index + ", maxLocals=" + locals.size());
      }
    }

    private void clearLocal(int index) {
      Value current = locals.get(index);

      if (current.kind == Kind.WIDE_TAIL && index > 0) {
        Value previous = locals.get(index - 1);

        if (previous.kind == Kind.LONG ||
            previous.kind == Kind.DOUBLE) {
          locals.set(index - 1, Value.top());
        }
      }

      if ((current.kind == Kind.LONG ||
           current.kind == Kind.DOUBLE) &&
          index + 1 < locals.size()) {
        locals.set(index + 1, Value.top());
      }

      locals.set(index, Value.top());
    }

    /** Ganti semua salinan objek uninitialized di stack dan locals. */
    public void initialize(Value from, Value to) {
      for (int i = 0; i < stack.size(); i++) {
        if (stack.get(i).equals(from))
          stack.set(i, to);
      }
      for (int i = 0; i < locals.size(); i++) {
        if (locals.get(i).equals(from))
          locals.set(i, to);
      }
    }

    public Frame copy() {
      return new Frame(maxStack, stack, locals);
    }

    public void clear() {
      stack.clear();
    }

    public boolean mergeFrom(Frame incoming)
        throws IOException {

      if (incoming == null)
        throw new IOException("Incoming frame null");

      if (stack.size() != incoming.stack.size()) {
        throw new IOException(
            "Jumlah nilai stack berbeda: " +
            stack.size() + " vs " + incoming.stack.size());
      }

      if (slotCount() != incoming.slotCount()) {
        throw new IOException(
            "Lebar slot stack berbeda: " +
            slotCount() + " vs " + incoming.slotCount());
      }

      if (locals.size() != incoming.locals.size()) {
        throw new IOException(
            "Ukuran local frame berbeda: " +
            locals.size() + " vs " + incoming.locals.size());
      }

      boolean changed = false;

      for (int i = 0; i < stack.size(); i++) {
        Value current = stack.get(i);
        Value merged = mergeValue(
            current, incoming.stack.get(i));

        if (!current.equals(merged)) {
          stack.set(i, merged);
          changed = true;
        }
      }

      for (int i = 0; i < locals.size(); i++) {
        Value current = locals.get(i);
        Value merged = mergeLocal(
            current, incoming.locals.get(i));

        if (!current.equals(merged)) {
          locals.set(i, merged);
          changed = true;
        }
      }

      if (normalizeWideLocals())
        changed = true;

      return changed;
    }

    private boolean normalizeWideLocals() {
      boolean changed = false;

      for (int i = 0; i < locals.size(); i++) {
        Value current = locals.get(i);

        if (current.kind == Kind.LONG ||
            current.kind == Kind.DOUBLE) {

          if (i + 1 >= locals.size() ||
              locals.get(i + 1).kind != Kind.WIDE_TAIL) {
            locals.set(i, Value.top());
            changed = true;
          } else {
            i++;
          }

        } else if (current.kind == Kind.WIDE_TAIL) {
          locals.set(i, Value.top());
          changed = true;
        }
      }

      return changed;
    }

    private static Value mergeLocal(Value a, Value b)
        throws IOException {

      if (a.equals(b))
        return a;

      if (a.kind == Kind.TOP || b.kind == Kind.TOP)
        return Value.top();

      if (a.kind == Kind.WIDE_TAIL ||
          b.kind == Kind.WIDE_TAIL) {
        return a.kind == Kind.WIDE_TAIL &&
            b.kind == Kind.WIDE_TAIL
            ? Value.wideTail() : Value.top();
      }

      try {
        return mergeValue(a, b);
      } catch (IOException incompatible) {
        return Value.top();
      }
    }

    private static Value mergeValue(
        Value a, Value b) throws IOException {

      if (a.equals(b))
        return a;

      if (a.kind == Kind.NULL &&
          b.kind == Kind.REFERENCE)
        return b;

      if (b.kind == Kind.NULL &&
          a.kind == Kind.REFERENCE)
        return a;

      if (a.kind == Kind.REFERENCE &&
          b.kind == Kind.REFERENCE) {
        if (a.descriptor == null ||
            b.descriptor == null ||
            !a.descriptor.equals(b.descriptor)) {
          return Value.reference("Ljava/lang/Object;");
        }

        return a;
      }

      throw new IOException(
          "Tipe stack tidak kompatibel saat merge: " +
          a + " vs " + b);
    }

    @Override
    public String toString() {
      return "stack=" + stack +
          " locals=" + locals +
          " slots=" + slotCount();
    }
  }

  public static final class Type {
    public final Kind kind;
    public final String descriptor;
    public final int width;

    private Type(
        Kind kind, String descriptor, int width) {
      this.kind = kind;
      this.descriptor = descriptor;
      this.width = width;
    }

    @Override
    public String toString() {
      return descriptor;
    }
  }

  public static final class MethodDescriptor {
    public final List<Type> parameters;
    public final Type returnType;

    private MethodDescriptor(
        List<Type> parameters, Type returnType) {
      this.parameters = Collections.unmodifiableList(
          new ArrayList<>(parameters));
      this.returnType = returnType;
    }

    public int parameterSlots() {
      int count = 0;

      for (Type type : parameters)
        count += type.width;

      return count;
    }

    @Override
    public String toString() {
      return parameters + " -> " + returnType;
    }
  }

  public static Type parseFieldDescriptor(String descriptor)
      throws IOException {

    if (descriptor == null || descriptor.length() == 0)
      throw new IOException("Field descriptor kosong");

    Cursor cursor = new Cursor(descriptor);
    Type type = parseType(cursor, false);

    if (cursor.position != descriptor.length())
      throw new IOException(
          "Sisa field descriptor: " + descriptor);

    return type;
  }

  public static MethodDescriptor parseMethodDescriptor(
      String descriptor) throws IOException {

    if (descriptor == null ||
        descriptor.length() < 3 ||
        descriptor.charAt(0) != '(') {
      throw new IOException(
          "Method descriptor tidak valid: " + descriptor);
    }

    Cursor cursor = new Cursor(descriptor);
    cursor.position++;

    List<Type> parameters = new ArrayList<>();

    while (cursor.position < descriptor.length() &&
           descriptor.charAt(cursor.position) != ')') {

      Type parameter = parseType(cursor, false);
      parameters.add(parameter);
    }

    if (cursor.position >= descriptor.length() ||
        descriptor.charAt(cursor.position) != ')') {
      throw new IOException(
          "Penutup parameter ')' tidak ditemukan: " +
          descriptor);
    }

    cursor.position++;

    Type result = parseType(cursor, true);

    if (cursor.position != descriptor.length())
      throw new IOException(
          "Sisa method descriptor: " + descriptor);

    return new MethodDescriptor(parameters, result);
  }


  public static final class MemberRef {
    public final int constantPoolIndex;
    public final int tag;
    public final String owner;
    public final String name;
    public final String descriptor;

    private MemberRef(
        int index, int tag, String owner,
        String name, String descriptor) {
      this.constantPoolIndex = index;
      this.tag = tag;
      this.owner = owner;
      this.name = name;
      this.descriptor = descriptor;
    }

    public boolean isField() {
      return tag == 9;
    }

    public boolean isMethod() {
      return tag == 10 || tag == 11;
    }

    public boolean isInterfaceMethod() {
      return tag == 11;
    }

    @Override
    public String toString() {
      return owner + "." + name + descriptor +
          " [tag=" + tag + "]";
    }
  }

  /**
   * Resolve CONSTANT_Fieldref, CONSTANT_Methodref,
   * atau CONSTANT_InterfaceMethodref.
   */
  public static MemberRef resolveMemberRef(
      NefDex.ClassInfo owner, int index)
      throws IOException {

    if (owner == null || owner.constantPool == null)
      throw new IOException("ClassInfo/constant pool null");

    NefDex.ConstantPoolEntry ref =
        NefDex.constant(owner, index);

    if (ref.tag != 9 && ref.tag != 10 && ref.tag != 11)
      throw new IOException(
          "Constant pool bukan member reference: " +
          index + ", tag=" + ref.tag);

    String className =
        NefDex.className(owner.constantPool, ref.a);

    NefDex.ConstantPoolEntry nat =
        NefDex.constant(owner, ref.b);

    if (nat.tag != 12)
      throw new IOException(
          "NameAndType tidak valid pada indeks " + ref.b);

    String name = NefDex.utf(owner.constantPool, nat.a);
    String descriptor = NefDex.utf(
        owner.constantPool, nat.b);

    if (name.length() == 0)
      throw new IOException("Nama member kosong");

    if (ref.tag == 9) {
      parseFieldDescriptor(descriptor);
    } else {
      parseMethodDescriptor(descriptor);
    }

    return new MemberRef(
        index, ref.tag, className, name, descriptor);
  }


  /**
   * Mengubah descriptor Type menjadi Value operand stack.
   * Void tidak boleh menjadi nilai operand stack.
   */
  public static Value valueFromType(Type type)
      throws IOException {

    if (type == null || type.kind == null || type.width == 0)
      throw new IOException("Void bukan nilai operand stack");

    if (type.kind == Kind.REFERENCE)
      return Value.reference(type.descriptor);

    return Value.of(type.kind);
  }

  /**
   * Membuat frame awal berdasarkan access flags dan descriptor.
   *
   * UNINITIALIZED dengan allocationOffset -1 menandai
   * uninitialized this pada constructor.
   */
  public static Frame initialFrame(
      NefDex.ClassInfo owner,
      NefDex.Method method) throws IOException {

    if (owner == null || method == null)
      throw new IOException("ClassInfo/Method null");

    if (owner.name == null || owner.name.length() == 0)
      throw new IOException("Nama class pemilik kosong");

    if (method.name == null || method.descriptor == null)
      throw new IOException("Nama/descriptor method kosong");

    MethodDescriptor descriptor =
        parseMethodDescriptor(method.descriptor);

    Frame frame = new Frame(
        method.maxStack, method.maxLocals);

    int localIndex = 0;
    boolean isStatic = (method.accessFlags & 0x0008) != 0;

    if (!isStatic) {
      String ownerDescriptor = "L" + owner.name + ";";

      Value thisValue = method.name.equals("<init>")
          ? Value.uninitialized(ownerDescriptor, -1)
          : Value.reference(ownerDescriptor);

      frame.storeLocal(localIndex++, thisValue);
    }

    for (Type parameter : descriptor.parameters) {
      frame.storeLocal(
          localIndex, valueFromType(parameter));

      localIndex += parameter.width;
    }

    return frame;
  }

  /**
   * Resolve CONSTANT_Dynamic (tag 17).
   * Hasilnya adalah field type.
   */
  public static Type resolveDynamicConstantType(
      NefDex.ClassInfo owner, int index)
      throws IOException {

    NefDex.ConstantPoolEntry entry =
        NefDex.constant(owner, index);

    if (entry.tag != 17)
      throw new IOException(
          "Bukan CONSTANT_Dynamic: index=" + index +
          ", tag=" + entry.tag);

    NefDex.ConstantPoolEntry nat =
        NefDex.constant(owner, entry.b);

    if (nat.tag != 12)
      throw new IOException(
          "NameAndType Dynamic tidak valid: " + entry.b);

    String name = NefDex.utf(owner.constantPool, nat.a);
    String descriptor = NefDex.utf(
        owner.constantPool, nat.b);

    if (name.length() == 0)
      throw new IOException("Nama Dynamic kosong");

    return parseFieldDescriptor(descriptor);
  }

  /**
   * Resolve CONSTANT_InvokeDynamic (tag 18).
   * Hasilnya adalah method descriptor.
   */
  public static MethodDescriptor resolveInvokeDynamicDescriptor(
      NefDex.ClassInfo owner, int index)
      throws IOException {

    NefDex.ConstantPoolEntry entry =
        NefDex.constant(owner, index);

    if (entry.tag != 18)
      throw new IOException(
          "Bukan CONSTANT_InvokeDynamic: index=" + index +
          ", tag=" + entry.tag);

    NefDex.ConstantPoolEntry nat =
        NefDex.constant(owner, entry.b);

    if (nat.tag != 12)
      throw new IOException(
          "NameAndType InvokeDynamic tidak valid: " +
          entry.b);

    String name = NefDex.utf(owner.constantPool, nat.a);
    String descriptor = NefDex.utf(
        owner.constantPool, nat.b);

    if (name.length() == 0)
      throw new IOException("Nama InvokeDynamic kosong");

    return parseMethodDescriptor(descriptor);
  }

  /**
   * Mengambil nilai dengan Kind yang diwajibkan.
   */
  public static Value popKind(Frame frame, Kind expected)
      throws IOException {

    if (frame == null || expected == null)
      throw new IOException("Frame/Kind null");

    Value value = frame.pop();

    if (value.kind != expected)
      throw new IOException(
          "Tipe stack tidak sesuai: diharapkan " +
          expected + ", ditemukan " + value);

    return value;
  }

  public static Value popInt(Frame frame)
      throws IOException {
    return popKind(frame, Kind.INT);
  }

  public static Value popFloat(Frame frame)
      throws IOException {
    return popKind(frame, Kind.FLOAT);
  }

  public static Value popLong(Frame frame)
      throws IOException {
    return popKind(frame, Kind.LONG);
  }

  public static Value popDouble(Frame frame)
      throws IOException {
    return popKind(frame, Kind.DOUBLE);
  }

  /**
   * Reference biasa atau null.
   * Uninitialized reference sengaja tidak diterima
   * oleh helper umum ini.
   */
  public static Value popReference(Frame frame)
      throws IOException {

    if (frame == null)
      throw new IOException("Frame null");

    Value value = frame.pop();

    if (value.kind != Kind.REFERENCE &&
        value.kind != Kind.NULL) {
      throw new IOException(
          "Diharapkan reference, ditemukan " + value);
    }

    return value;
  }

  public static Value popCategory1(Frame frame)
      throws IOException {

    if (frame == null)
      throw new IOException("Frame null");

    Value value = frame.pop();

    if (value.width() != 1)
      throw new IOException(
          "Diharapkan category-1, ditemukan " + value);

    return value;
  }

  public static Value popCategory2(Frame frame)
      throws IOException {

    if (frame == null)
      throw new IOException("Frame null");

    Value value = frame.pop();

    if (value.width() != 2)
      throw new IOException(
          "Diharapkan category-2, ditemukan " + value);

    return value;
  }

  public static void pushType(Frame frame, Type type)
      throws IOException {
    if (frame == null)
      throw new IOException("Frame null");

    frame.push(valueFromType(type));
  }

  private static final class Cursor {
    final String text;
    int position;

    Cursor(String text) {
      this.text = text;
    }
  }

  private static Type parseType(
      Cursor cursor, boolean allowVoid) throws IOException {

    String text = cursor.text;
    int start = cursor.position;

    if (start >= text.length())
      throw new IOException("Descriptor terpotong: " + text);

    char c = text.charAt(cursor.position++);

    switch (c) {
      case 'B':
      case 'C':
      case 'I':
      case 'S':
      case 'Z':
        return new Type(
            Kind.INT, text.substring(start, cursor.position), 1);

      case 'F':
        return new Type(
            Kind.FLOAT, "F", 1);

      case 'J':
        return new Type(
            Kind.LONG, "J", 2);

      case 'D':
        return new Type(
            Kind.DOUBLE, "D", 2);

      case 'V':
        if (!allowVoid)
          throw new IOException(
              "Void tidak valid di sini: " + text);

        return new Type(
            null, "V", 0);

      case 'L': {
        int end = text.indexOf(';', cursor.position);

        if (end < 0 || end == cursor.position)
          throw new IOException(
              "Object descriptor tidak valid: " + text);

        String name = text.substring(
            cursor.position, end);

        if (name.indexOf('.') >= 0 ||
            name.indexOf('[') >= 0) {
          throw new IOException(
              "Nama object descriptor tidak valid: " + text);
        }

        cursor.position = end + 1;

        return new Type(
            Kind.REFERENCE,
            text.substring(start, cursor.position), 1);
      }

      case '[': {
        while (cursor.position < text.length() &&
               text.charAt(cursor.position) == '[') {
          cursor.position++;
        }

        Type component = parseType(cursor, false);

        if (component.kind == null)
          throw new IOException(
              "Array tidak boleh berisi void: " + text);

        return new Type(
            Kind.REFERENCE,
            text.substring(start, cursor.position), 1);
      }

      default:
        throw new IOException(
            "Tipe descriptor tidak dikenal '" + c +
            "' pada " + text);
    }
  }
}
