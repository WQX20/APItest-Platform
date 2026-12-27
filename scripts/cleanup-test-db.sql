-- P1 写路径用例（cases/p1-write.yaml）跑完后的清理脚本
-- 只对被测服务的【测试库】执行：先确认 DB_NAME = nmr_platform_test，不要指向开发库 nmr_platform
-- 用法：mysql -u root -p < scripts\cleanup-test-db.sql
USE nmr_platform_test;

DELETE FROM course_assignment_submissions;
DELETE FROM course_assignments;
DELETE FROM course_resources;
DELETE FROM user_data;
DELETE FROM users WHERE user_type = 'student';

-- 上传文件目录同步清理（在核磁项目 server 目录下执行）：
--   Remove-Item -Recurse -Force .\uploads\_test
