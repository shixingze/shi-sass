/**
 * 稳定契约:对外事件与 DTO。
 *
 * <p>本包与 {@code spi} 包是核心对使用者承诺兼容的部分(见架构文档 4.2):
 * <ul>
 *   <li>主版本内只做增量,不删除、不改签名;</li>
 *   <li>晋升到正式版本后受 japicmp 二进制兼容检查(mvn -P compat);</li>
 *   <li>其余包(controller / service / mapper / entity / dto / convert / policy / jobs)
 *       属于内部实现,随时可变,<b>使用者不得依赖</b>——由 ArchUnit 规则强制。</li>
 * </ul>
 *
 * <p>这里放跨模块或对外发布的事件;扩展点接口放在 {@code spi}。
 */
package com.shi.saas.module.system.api;
