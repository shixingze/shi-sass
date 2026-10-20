package com.shi.saas.framework.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AuditDiffTest {

    static class Base {
        Long id = 1L;
        Long tenantId = 7L;
        LocalDateTime updatedAt = LocalDateTime.now();
        Integer version = 0;
    }

    static class Customer extends Base {
        @DataClass(value = Level.PUBLIC, label = "名称")
        String name;
        @DataClass(value = Level.CONFIDENTIAL, label = "邮箱")
        String email;
        @DataClass(value = Level.RESTRICTED, label = "证件号")
        String cardNo;
        // 没有标注,但名称含 password:兜底按 RESTRICTED
        String password;
        // 没有标注:INTERNAL
        String remark;
        Long ownerId;
        @DataClass(value = Level.INTERNAL, label = "须改密")
        Integer mustChangePassword;
    }

    private static Map<String, FieldChange> byField(List<FieldChange> changes) {
        return changes.stream().collect(Collectors.toMap(FieldChange::field, Function.identity()));
    }

    private static Customer customer(String name, String email, String card, String password, String remark) {
        Customer c = new Customer();
        c.name = name;
        c.email = email;
        c.cardNo = card;
        c.password = password;
        c.remark = remark;
        return c;
    }

    @Test
    void updateRecordsOnlyChangedFieldsAndNeverCommonFields() {
        Customer before = customer("甲", "alice@example.com", "110101", "hash1", "a");
        Customer after = customer("乙", "alice@example.com", "110101", "hash1", "a");
        after.version = 5;
        after.updatedAt = before.updatedAt.plusDays(1);
        after.tenantId = 99L;

        List<FieldChange> changes = AuditDiff.of(before, after);

        assertThat(changes).hasSize(1);
        FieldChange change = changes.get(0);
        assertThat(change.field()).isEqualTo("name");
        assertThat(change.label()).isEqualTo("名称");
        assertThat(change.oldValue()).isEqualTo("甲");
        assertThat(change.newValue()).isEqualTo("乙");
        assertThat(change.level()).isEqualTo(Level.PUBLIC);
    }

    @Test
    void restrictedFieldsRecordOnlyThatTheyChangedNeverTheValue() {
        Customer before = customer("甲", "a@b.com", "110101199001011234", "hash-old", null);
        Customer after = customer("甲", "a@b.com", "110101199009099999", "hash-new", null);

        Map<String, FieldChange> changes = byField(AuditDiff.of(before, after));

        assertThat(changes.keySet()).containsExactlyInAnyOrder("cardNo", "password");
        for (FieldChange change : changes.values()) {
            assertThat(change.level()).isEqualTo(Level.RESTRICTED);
            assertThat(change.oldValue()).isNull();
            assertThat(change.newValue()).isNull();
        }
        // 序列化后的 JSON 里也不能出现任何原值
        String json = toJson(changes.values());
        assertThat(json).doesNotContain("110101").doesNotContain("hash-");
    }

    @Test
    void unannotatedSensitiveNamesAreRestrictedAsASafetyNet() {
        Customer before = customer("甲", null, null, "x", null);
        Customer after = customer("甲", null, null, "y", null);

        FieldChange change = AuditDiff.of(before, after).get(0);

        assertThat(change.field()).isEqualTo("password");
        assertThat(change.level()).isEqualTo(Level.RESTRICTED);
        assertThat(change.oldValue()).isNull();
    }

    @Test
    void annotationWinsOverNamePattern() {
        Customer before = customer("甲", null, null, null, null);
        Customer after = customer("甲", null, null, null, null);
        after.mustChangePassword = 1;

        FieldChange change = AuditDiff.of(before, after).get(0);

        assertThat(change.field()).isEqualTo("mustChangePassword");
        assertThat(change.level()).isEqualTo(Level.INTERNAL);
        assertThat(change.newValue()).isEqualTo(1);
    }

    @Test
    void confidentialFieldsAreMasked() {
        Customer before = customer("甲", "alice@example.com", null, null, null);
        Customer after = customer("甲", "bob@example.com", null, null, null);

        FieldChange change = AuditDiff.of(before, after).get(0);

        assertThat(change.level()).isEqualTo(Level.CONFIDENTIAL);
        assertThat(change.oldValue()).isEqualTo("al*************om");
        assertThat(change.newValue()).isEqualTo("bo***********om");
        assertThat(toJson(List.of(change))).doesNotContain("alice").doesNotContain("bob");
    }

    @Test
    void createRecordsAllNonNullFieldsAsNewAndDeleteAsOld() {
        Customer created = customer("甲", null, "110101", "hash", "备注");

        Map<String, FieldChange> added = byField(AuditDiff.of(null, created));
        assertThat(added.keySet()).containsExactlyInAnyOrder("name", "cardNo", "password", "remark");
        assertThat(added.get("name").oldValue()).isNull();
        assertThat(added.get("name").newValue()).isEqualTo("甲");
        assertThat(added.get("cardNo").newValue()).isNull();

        Map<String, FieldChange> removed = byField(AuditDiff.of(created, null));
        assertThat(removed.keySet()).containsExactlyInAnyOrder("name", "cardNo", "password", "remark");
        assertThat(removed.get("name").oldValue()).isEqualTo("甲");
        assertThat(removed.get("name").newValue()).isNull();
    }

    @Test
    void longValuesBecomeStringsToAvoidPrecisionLoss() {
        Customer before = customer("甲", null, null, null, null);
        Customer after = customer("甲", null, null, null, null);
        after.ownerId = 1_234_567_890_123_456_789L;

        FieldChange change = AuditDiff.of(before, after).get(0);

        assertThat(change.newValue()).isEqualTo("1234567890123456789");
    }

    @Test
    void callerCanForceFieldsRestricted() {
        Customer before = customer("甲", null, null, null, "old-secret-note");
        Customer after = customer("甲", null, null, null, "new-secret-note");

        List<FieldChange> changes = AuditDiff.of(before, after, Set.of("remark"));

        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).level()).isEqualTo(Level.RESTRICTED);
        assertThat(toJson(changes)).doesNotContain("secret-note");
    }

    @Test
    void identicalOrNullInputsProduceNothing() {
        Customer same = customer("甲", "a@b.com", null, null, null);
        assertThat(AuditDiff.of(same, same)).isEmpty();
        assertThat(AuditDiff.of(null, null)).isEmpty();
    }

    @Test
    void collectionDiffIgnoresOrderAndReportsSortedValues() {
        assertThat(AuditDiff.collection("roles", "角色", List.of("b", "a"), List.of("a", "b"))).isEmpty();

        List<FieldChange> changes = AuditDiff.collection("roles", "角色", List.of("b", "a"), List.of("c", "a"));
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).oldValue()).isEqualTo("a,b");
        assertThat(changes.get(0).newValue()).isEqualTo("a,c");
    }

    @Test
    void serializedFormUsesOldAndNewKeys() throws Exception {
        String json = new ObjectMapper().writeValueAsString(
                new FieldChange("name", "名称", "a", "b", Level.PUBLIC));
        assertThat(json).contains("\"old\":\"a\"").contains("\"new\":\"b\"").contains("\"level\":\"PUBLIC\"");
    }

    private static String toJson(Object value) {
        try {
            return new ObjectMapper().writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
