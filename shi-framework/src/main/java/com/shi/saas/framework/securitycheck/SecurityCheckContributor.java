package com.shi.saas.framework.securitycheck;

import java.util.List;

/**
 * 体检项的扩展点(架构文档第 4.3 节):把实现暴露为 Spring Bean,体检页就会带上这些检查项。
 * 检查项在调用体检的请求线程里按顺序执行,可以直接使用 Mapper(租户上下文已就绪)。
 */
public interface SecurityCheckContributor {

    List<SecurityCheck> checks();
}
