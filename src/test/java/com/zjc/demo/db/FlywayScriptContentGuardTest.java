package com.zjc.demo.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 已发布迁移脚本的内容指纹守卫：Flyway 对整文件做 CRC，改任何一行（包括注释）都会
 * 改变 checksum——而 Testcontainers 每次建空库永远测不出这类问题，只有已应用过旧脚本
 * 的库会在下次启动 validate 时炸（Migration checksum mismatch）。
 *
 * <p>
 * 守卫方式：锁定每个已发布脚本的 SHA-256 前缀，谁改了已跑过的脚本这里就红。
 * 正确的修正姿势是「还原旧脚本 + 新增一个 V 脚本做修正」（参考 V20261228.5），
 * 新增脚本时必须把它的指纹登记进本测试——迁移是高危动作，登记动作本身就是 review 闸口。
 *
 * @author jiancai.zhong
 */
@DisplayName("迁移脚本内容指纹守卫")
class FlywayScriptContentGuardTest {

    /**
     * 已发布脚本 → 内容 SHA-256（前 16 位十六进制）。 fingerprint 与文件一一对应，
     * 修改已发布脚本的任何内容（包括注释与空白）都会命中失败。
     */
    private static final Map<String, String> PUBLISHED_SHA256 = Map.ofEntries(
            Map.entry("V20261224.1__init_full_schema.sql", "2d080f1f5ae66e6e"),
            Map.entry("V20261224.2__init_full_data.sql", "632999da4075817a"),
            Map.entry("V20261224.3__create_sys_log_tables.sql", "c2c164eb7fe555f8"),
            Map.entry("V20261224.4__create_rbac_tables.sql", "34e03e7ee76a7fb5"),
            Map.entry("V20261226.1__add_default_admin.sql", "bdccbbc743332276"),
            Map.entry("V20261228.1__create_sys_audit_log.sql", "6f4b5f33b2e0377d"),
            Map.entry("V20261228.2__create_mail_tables.sql", "6ecc74a360882ccf"),
            Map.entry("V20261228.3__fix_mail_template_unique.sql", "e91cf5f9a09bad6f"),
            Map.entry("V20261228.4__seed_user_role.sql", "1f0ea327f6b4732c"),
            Map.entry("V20261228.5__fix_mail_template_subject_comment.sql", "1fbfaaff6bbdb8db"));

    /**
     * 迁移脚本目录（相对仓库根，与 Maven 工作目录一致）。
     */
    private static final Path DB_DIR = Path.of("src/main/resources/db");

    /**
     * 逐个脚本校验指纹：内容被改即失败，失败消息里给出实际指纹供登记新脚本时参考。
     *
     * @throws Exception 读文件失败
     */
    @Test
    @DisplayName("已发布脚本内容不可变，新增脚本必须登记指纹")
    void publishedScriptsAreImmutable() throws Exception {
        try (Stream<Path> scripts = Files.list(DB_DIR)) {
            List<Path> found = scripts.filter(p -> p.getFileName().toString().matches("V\\d{8}\\.\\d+__.*\\.sql"))
                    .sorted().toList();
            for (Path script : found) {
                String name = script.getFileName().toString();
                String expected = PUBLISHED_SHA256.get(name);
                String actual = sha256Prefix(script);
                assertThat(expected)
                        .withFailMessage("脚本 %s 未登记指纹——新增迁移必须把指纹 %s 登进 PUBLISHED_SHA256", name, actual)
                        .isNotNull();
                assertThat(actual)
                        .withFailMessage("""
                                脚本 %s 内容被修改（期望 %s，实际 %s）——已发布迁移不可变， \
                                存量库下次启动会 checksum mismatch。请还原该文件，\
                                把修正放进新的 V 脚本（参考 V20261228.5），并把新脚本指纹登记进来""", name, expected, actual)
                        .isEqualTo(expected);
            }
        }
    }

    /**
     * 计算脚本文件 SHA-256 的前 16 位十六进制。
     *
     * @param script 脚本文件
     * @return 指纹前缀
     * @throws Exception 读取失败
     */
    private static String sha256Prefix(Path script) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(Files.readAllBytes(script));
        return HexFormat.of().formatHex(hash).substring(0, 16);
    }
}
