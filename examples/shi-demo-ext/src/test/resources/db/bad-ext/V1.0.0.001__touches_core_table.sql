-- 故意违规的扩展脚本:企图修改核心表。启动时应被静态检查拒绝。
ALTER TABLE `sys_user` ADD COLUMN `evil` VARCHAR(10) NULL;
