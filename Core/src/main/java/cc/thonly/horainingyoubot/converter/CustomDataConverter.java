package cc.thonly.horainingyoubot.converter;

import cc.thonly.horainingyoubot.data.db.CustomData;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Converter
public class CustomDataConverter implements AttributeConverter<CustomData, String> {

    private static final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String convertToDatabaseColumn(CustomData attribute) {
        try {
            if (attribute == null) return "{}";
            return mapper.writeValueAsString(attribute);
        } catch (Exception e) {
            // 修复：原实现静默返回 "{}"，任何序列化失败都会把该用户/群的全部扩展数据清空。
            // 现在直接中止写入，让事务回滚，避免「看起来保存成功、数据其实没了」。
            throw new IllegalStateException("CustomData 序列化失败，已中止写入以避免数据丢失", e);
        }
    }

    @Override
    public CustomData convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return new CustomData();
        }
        try {
            return mapper.readValue(dbData, CustomData.class);
        } catch (Exception e) {
            // 读取失败无法回滚，只能回退为空对象，但必须留下明确日志方便排查
            log.error("CustomData 反序列化失败，本条记录将按空数据处理。原始内容：{}", dbData, e);
            return new CustomData();
        }
    }
}