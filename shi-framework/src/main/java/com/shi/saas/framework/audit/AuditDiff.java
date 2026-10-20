package com.shi.saas.framework.audit;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.SensitiveDataMasker;
import com.shi.saas.framework.dataclass.SensitiveNames;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生成字段级变更:{@code AuditDiff.of(before, after)}。
 * <ul>
 *   <li>新增(before 为 null)记录所有非空字段的新值;删除(after 为 null)记录所有非空字段的旧值;更新只记录有变化的字段。</li>
 *   <li>按 {@link DataClass} 级别处理:RESTRICTED 只记"已变更"(不记值),CONFIDENTIAL 记脱敏值。</li>
 *   <li>公共字段(id、租户、创建/更新信息、逻辑删除、版本号)不记录。</li>
 *   <li>名称含 password / secret / token 等的字段即使忘了标注也按 RESTRICTED 处理(兜底)。</li>
 *   <li>Long 一律转成字符串(与接口一致,避免前端精度丢失);其他非基础类型用 toString。</li>
 * </ul>
 */
public final class AuditDiff {

    /** 公共字段:不是业务含义上的"变更"。 */
    private static final Set<String> COMMON_FIELDS = Set.of(
            "id", "tenantId", "createdBy", "createdAt", "updatedBy", "updatedAt", "deleted", "version", "serialVersionUID");

    private static final Map<Class<?>, List<Field>> FIELDS = new ConcurrentHashMap<>();

    private AuditDiff() {
    }

    public static List<FieldChange> of(Object before, Object after) {
        return of(before, after, Set.of());
    }

    /**
     * @param restrictedFields 额外按 RESTRICTED 处理的字段名(运行时才知道是否敏感的字段,例如 sensitive=1 的参数值)
     */
    public static List<FieldChange> of(Object before, Object after, Set<String> restrictedFields) {
        if (before == null && after == null) {
            return List.of();
        }
        Class<?> type = (after != null ? after : before).getClass();
        List<FieldChange> result = new ArrayList<>();
        for (Field field : fieldsOf(type)) {
            Object oldValue = before == null ? null : read(field, before);
            Object newValue = after == null ? null : read(field, after);
            if (Objects.equals(oldValue, newValue)) {
                continue;
            }
            DataClass meta = field.getAnnotation(DataClass.class);
            Level level = levelOf(field, meta, restrictedFields);
            String label = meta == null || meta.label().isEmpty() ? field.getName() : meta.label();
            result.add(switch (level) {
                case RESTRICTED -> new FieldChange(field.getName(), label, null, null, level);
                case CONFIDENTIAL -> {
                    MaskType mask = SensitiveDataMasker.resolve(level, meta == null ? MaskType.DEFAULT : meta.mask());
                    yield new FieldChange(field.getName(), label, mask(oldValue, mask), mask(newValue, mask), level);
                }
                default -> new FieldChange(field.getName(), label, normalize(oldValue), normalize(newValue), level);
            });
        }
        return result;
    }

    /**
     * 集合型变更(角色、菜单、部门 ID 等关系数据):按元素集合比较,忽略顺序;有变化时返回一条,值是排序后逗号分隔的文本。
     * 元素是业务编码或 ID,不含敏感内容;需要隐藏时请改用 {@link FieldChange#restricted}。
     */
    public static List<FieldChange> collection(String field, String label,
                                               java.util.Collection<?> before, java.util.Collection<?> after) {
        java.util.TreeSet<String> oldSet = new java.util.TreeSet<>();
        java.util.TreeSet<String> newSet = new java.util.TreeSet<>();
        before.forEach(e -> oldSet.add(String.valueOf(e)));
        after.forEach(e -> newSet.add(String.valueOf(e)));
        if (oldSet.equals(newSet)) {
            return List.of();
        }
        return List.of(new FieldChange(field, label, String.join(",", oldSet), String.join(",", newSet), Level.INTERNAL));
    }

    private static Level levelOf(Field field, DataClass meta, Set<String> restrictedFields) {
        if (restrictedFields.contains(field.getName())) {
            return Level.RESTRICTED;
        }
        if (meta != null) {
            return meta.value();
        }
        return SensitiveNames.matches(field.getName()) ? Level.RESTRICTED : Level.INTERNAL;
    }

    private static List<Field> fieldsOf(Class<?> type) {
        return FIELDS.computeIfAbsent(type, t -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = t; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    int m = f.getModifiers();
                    if (Modifier.isStatic(m) || Modifier.isTransient(m) || f.isSynthetic()
                            || COMMON_FIELDS.contains(f.getName())) {
                        continue;
                    }
                    f.setAccessible(true);
                    fields.add(f);
                }
            }
            return List.copyOf(fields);
        });
    }

    private static Object read(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object normalize(Object value) {
        if (value == null || value instanceof Boolean || value instanceof Integer || value instanceof Short
                || value instanceof Byte || value instanceof String) {
            return value;
        }
        if (value instanceof Long || value instanceof BigInteger || value instanceof BigDecimal) {
            return value.toString();
        }
        return String.valueOf(value);
    }

    /** CONFIDENTIAL:与响应脱敏用同一个工具,审计里看到的和接口里看到的一致。 */
    private static String mask(Object value, MaskType type) {
        return value == null ? null : SensitiveDataMasker.mask(String.valueOf(value), type);
    }
}
