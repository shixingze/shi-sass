package com.shi.saas.module.system.service;

import com.shi.saas.framework.dataclass.DataCipher;
import java.util.Set;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.common.util.Like;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.module.system.convert.ConfigConvert;
import com.shi.saas.module.system.dto.config.ConfigCreateReq;
import com.shi.saas.module.system.dto.config.ConfigQuery;
import com.shi.saas.module.system.dto.config.ConfigResp;
import com.shi.saas.module.system.dto.config.ConfigUpdateReq;
import com.shi.saas.module.system.entity.SysConfig;
import com.shi.saas.module.system.mapper.SysConfigMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * 租户级参数配置。敏感参数(sensitive=1)的值在所有对外返回中替换为占位符;
 * 其他业务代码需要读取时用 {@link #getValue(String)}(服务内部调用,不经过接口)。
 * 敏感值目前以明文存库,加密存储随"数据分级"一起落地。
 */
@Service
public class ConfigService {

    public static final String MASK = "******";

    private final SysConfigMapper mapper;
    private final ConfigConvert convert;
    private final DataCipher cipher;

    public ConfigService(SysConfigMapper mapper, ConfigConvert convert, DataCipher cipher) {
        this.mapper = mapper;
        this.convert = convert;
        this.cipher = cipher;
    }

    public PageResult<ConfigResp> page(ConfigQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<SysConfig> wrapper = new LambdaQueryWrapper<SysConfig>()
                .and(keyword != null, w -> w.like(SysConfig::getConfigKey, keyword).or().like(SysConfig::getName, keyword))
                .orderByAsc(SysConfig::getConfigKey);
        Page<SysConfig> page = mapper.selectPage(Page.of(query.page(), query.size()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(this::view).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    public ConfigResp get(Long id) {
        return view(require(id));
    }

    /** 给其他业务代码用的读取入口(当前租户)。敏感参数在这里解密,不经过任何接口。 */
    public Optional<String> getValue(String key) {
        return Optional.ofNullable(mapper.selectOne(new LambdaQueryWrapper<SysConfig>().eq(SysConfig::getConfigKey, key)))
                .map(SysConfig::getConfigValue)
                .map(cipher::decrypt);
    }

    @Transactional
    public ConfigResp create(ConfigCreateReq req) {
        SysConfig entity = new SysConfig();
        entity.setConfigKey(req.configKey());
        entity.setSensitive(req.sensitive() == null ? 0 : req.sensitive());
        entity.setConfigValue(stored(req.configValue(), Integer.valueOf(1).equals(entity.getSensitive())));
        entity.setName(req.name().trim());
        entity.setRemark(req.remark());
        mapper.insert(entity);
        AuditContext.bizId(entity.getId());
        AuditContext.changes(AuditDiff.of(null, entity, restrictedFields(entity)));
        return view(entity);
    }

    @Transactional
    public ConfigResp update(Long id, ConfigUpdateReq req) {
        SysConfig current = require(id);
        boolean sensitive = Integer.valueOf(1).equals(current.getSensitive());
        if (sensitive && Integer.valueOf(0).equals(req.sensitive())) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "敏感参数不能改为非敏感;请删除后重新创建");
        }

        SysConfig patch = new SysConfig();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setName(req.name() == null ? null : req.name().trim());
        patch.setRemark(req.remark());
        patch.setSensitive(req.sensitive());
        // 敏感参数提交占位符表示保持原值,避免前端回显占位符再提交时把真实值覆盖掉
        boolean keepValue = req.configValue() == null || (sensitive && MASK.equals(req.configValue()));
        boolean becomesSensitive = !sensitive && Integer.valueOf(1).equals(req.sensitive());
        if (!keepValue) {
            patch.setConfigValue(stored(req.configValue(), sensitive || becomesSensitive));
        } else if (becomesSensitive) {
            // 值不变,但从此是敏感参数:已有的明文要一并加密
            patch.setConfigValue(stored(current.getConfigValue(), true));
        }
        if (mapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysConfig after = require(id);
        // 变更前后任一方为敏感参数,值都不进审计
        AuditContext.changes(AuditDiff.of(current, after,
                restrictedFields(sensitive || Integer.valueOf(1).equals(after.getSensitive()) ? after : current)));
        return view(after);
    }

    @Transactional
    public void delete(Long id) {
        SysConfig entity = require(id);
        mapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(entity, null, restrictedFields(entity)));
    }

    /** 敏感参数加密后存库;没有配置密钥就拒绝保存,而不是退回明文。 */
    private String stored(String value, boolean sensitive) {
        if (!sensitive || value == null || DataCipher.isEncrypted(value)) {
            return value;
        }
        if (!cipher.configured()) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR, "未配置数据加密密钥(SHI_DATA_KEYS_<ID>),无法保存敏感参数");
        }
        return cipher.encrypt(value);
    }

    /** 敏感参数的值不进审计(只记"已变更")。 */
    private static Set<String> restrictedFields(SysConfig entity) {
        return Integer.valueOf(1).equals(entity.getSensitive()) ? Set.of("configValue") : Set.of();
    }

    private SysConfig require(Long id) {
        SysConfig entity = mapper.selectById(id);
        if (entity == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return entity;
    }

    private ConfigResp view(SysConfig entity) {
        ConfigResp resp = convert.toResp(entity);
        if (!Integer.valueOf(1).equals(entity.getSensitive())) {
            return resp;
        }
        return new ConfigResp(resp.id(), resp.configKey(), MASK, resp.name(), resp.sensitive(),
                resp.remark(), resp.createdAt(), resp.updatedAt());
    }
}
