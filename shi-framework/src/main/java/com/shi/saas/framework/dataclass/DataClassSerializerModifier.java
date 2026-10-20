package com.shi.saas.framework.dataclass;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.util.List;

/**
 * 响应脱敏:给标注了 CONFIDENTIAL / RESTRICTED 的 String 属性换上脱敏序列化器。
 * <p>只替换"值的序列化器",属性名、null 处理、{@code @JsonInclude} 等仍由 Jackson 负责,
 * 所以对既有响应的形状没有任何影响。明文只在 {@link UnmaskContext#allow()} 之后输出。
 * <p>非 String 属性不能脱敏(脱敏后类型会变):标了高级别就在首次序列化时直接失败,而不是悄悄不处理。
 */
public class DataClassSerializerModifier extends BeanSerializerModifier {

    @Override
    public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription beanDesc,
                                                     List<BeanPropertyWriter> properties) {
        for (BeanPropertyWriter writer : properties) {
            DataClass meta = writer.getAnnotation(DataClass.class);
            if (meta == null) {
                continue;
            }
            MaskType type = SensitiveDataMasker.resolve(meta.value(), meta.mask());
            if (type == MaskType.NONE) {
                continue;
            }
            if (!writer.getType().hasRawClass(String.class)) {
                throw new IllegalStateException("%s.%s 标注了 %s,但类型是 %s:只有 String 属性可以脱敏"
                        .formatted(beanDesc.getBeanClass().getSimpleName(), writer.getName(), meta.value(),
                                writer.getType().getRawClass().getSimpleName()));
            }
            writer.assignSerializer(new MaskingSerializer(type));
        }
        return properties;
    }

    static final class MaskingSerializer extends StdSerializer<Object> {

        private final MaskType type;

        MaskingSerializer(MaskType type) {
            super(Object.class);
            this.type = type;
        }

        @Override
        public void serialize(Object value, JsonGenerator gen, SerializerProvider provider) throws IOException {
            // 构造时已保证属性类型是 String
            String text = (String) value;
            gen.writeString(UnmaskContext.allowed() ? text : SensitiveDataMasker.mask(text, type));
        }
    }
}
