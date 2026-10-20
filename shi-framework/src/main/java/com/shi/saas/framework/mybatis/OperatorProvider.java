package com.shi.saas.framework.mybatis;

import java.util.Optional;

/** 提供当前操作者,用于填充 createdBy/updatedBy。认证模块(M1)提供真实实现。 */
public interface OperatorProvider {

    Optional<Long> currentUserId();
}
