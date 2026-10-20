-- 本地开发 / 集成测试用的 MySQL 账号准备脚本。
-- 用 root(或有 CREATE USER 权限的账号)在 Navicat / mysql 命令行里执行一次。
-- 执行前请把两处 'CHANGE_ME' 换成你自己的口令。口令不要提交到仓库。

-- 1) 集成测试账号:只能创建/删除名称以 shi_it_ 开头的临时库,碰不到其他库
CREATE USER IF NOT EXISTS 'shi_it'@'localhost' IDENTIFIED BY 'CHANGE_ME';
GRANT ALL PRIVILEGES ON `shi\_it\_%`.* TO 'shi_it'@'localhost';

-- 2) (可选)本地运行 shi-server 用的库与运行时账号
--    迁移账号 shi_migrator 有 DDL 权限,运行账号 shi_app 只有 DML 权限(文档 02 第 3.4 节)
CREATE DATABASE IF NOT EXISTS `shi_saas` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'shi_migrator'@'localhost' IDENTIFIED BY 'CHANGE_ME';
GRANT ALL PRIVILEGES ON `shi_saas`.* TO 'shi_migrator'@'localhost';
CREATE USER IF NOT EXISTS 'shi_app'@'localhost' IDENTIFIED BY 'CHANGE_ME';
GRANT SELECT, INSERT, UPDATE, DELETE ON `shi_saas`.* TO 'shi_app'@'localhost';

FLUSH PRIVILEGES;
