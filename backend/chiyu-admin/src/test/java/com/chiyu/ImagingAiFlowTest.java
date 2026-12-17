package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ImagingAiInference;
import com.chiyu.domain.ImagingCorrection;
import com.chiyu.domain.ImagingModel;
import com.chiyu.domain.ImagingTrainSample;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ImagingAiCommands.CorrectionCommand;
import com.chiyu.dto.ImagingAiCommands.ModelCommand;
import com.chiyu.imaging.ImagingAiProperties;
import com.chiyu.imaging.ImagingAiService;
import com.chiyu.imaging.ImagingService;
import com.chiyu.repository.ImagingTrainSampleMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v46 影像 AI 推理与纠错闭环。
 * <p>
 * 重点验证「不阻断业务、不伪造结论」这条底线：边车没配时必须是 UNAVAILABLE 且结论为空；
 * 边车可用时结论落库、纠错只追加、训练集快照导出后不再被后续纠改变动。
 */
@SpringBootTest(properties = "chiyu.storage.root=target/test-uploads")
@ActiveProfiles("local")
@Transactional
class ImagingAiFlowTest {

    private static final long TENANT = 1002L;

    @Autowired private ImagingAiService aiService;
    @Autowired private ImagingService imagingService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private ImagingAiProperties aiProperties;
    @Autowired private ImagingTrainSampleMapper sampleMapper;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
        // 默认按「边车未接入」跑，需要边车的用例自己起本地桩
        aiProperties.setBaseUrl("");
    }

    @AfterEach
    void tearDown() {
        aiProperties.setBaseUrl("");
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1991, 5, 12), null, null, null, null, null,
                "自然到店", null, "成人", null, null));
    }

    private MockMultipartFile jpeg(String name) {
        byte[] b = new byte[2048];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        b[3] = (byte) 0xE0;
        for (int i = 4; i < b.length; i++) {
            b[i] = (byte) (i % 251);
        }
        return new MockMultipartFile("file", name, "image/jpeg", b);
    }

    private Long study(String imageType, String patientName, String phone) {
        ClinicPatient p = patient(patientName, phone);
        return imagingService.create(p.getId(), null, jpeg("ai-" + imageType + ".jpg"),
                imageType, LocalDate.now(), "全口", "ProMax", "v46 AI 测试").study().id();
    }

    private ImagingModel model(String code, String version, String modality) {
        return aiService.createModel(new ModelCommand(code, "龋齿检测 " + code, version, modality,
                "/v1/pano/caries", "{\"threshold\":0.3}", "v46 测试模型"));
    }

    @Test
    @DisplayName("模型登记：同编码同版本不可重复，停用后仍可查但不再参与推理")
    void modelRegistry() {
        ImagingModel m = model("PANO_CARIES", "1.0.0", "PANORAMIC");
        assertThat(m.getStatus()).isEqualTo(1);
        assertThat(m.getConfigJson()).contains("threshold");

        assertThatThrownBy(() -> model("PANO_CARIES", "1.0.0", "PANORAMIC"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已登记");

        ImagingModel renamed = aiService.updateModel(m.getId(), new ModelCommand("PANO_CARIES",
                "龋齿检测 v1.1", "1.0.0", "PANORAMIC", "/v1/pano/caries", null, null));
        assertThat(renamed.getModelName()).isEqualTo("龋齿检测 v1.1");

        aiService.disableModel(m.getId());
        assertThat(aiService.models()).extracting(ImagingModel::getStatus).contains(0);

        Long studyId = study("PANORAMIC", "AI 模型测试", "13900008601");
        assertThatThrownBy(() -> aiService.infer(studyId, m.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("停用");
    }

    @Test
    @DisplayName("边车未配置：写 UNAVAILABLE，不伪造结论，也不抛异常")
    void sidecarDisabled() {
        model("PANO_CARIES", "1.0.0", "PANORAMIC");
        Long studyId = study("PANORAMIC", "AI 未接入测试", "13900008602");

        ImagingAiInference inf = aiService.infer(studyId, null);
        assertThat(inf.getStatus()).isEqualTo("UNAVAILABLE");
        assertThat(inf.getErrorCode()).isEqualTo("SIDECAR_DISABLED");
        assertThat(inf.getFindingsJson()).isNull();
        assertThat(inf.getConfidence()).isNull();
        assertThat(inf.getFinishedAt()).isNotNull();
        assertThat(inf.getModelCode()).isEqualTo("PANO_CARIES");
        assertThat(inf.getModelVersion()).isEqualTo("1.0.0");
        assertThat(aiService.inferences(studyId)).extracting(ImagingAiInference::getId)
                .containsExactly(inf.getId());
        assertThat(aiService.status().sidecarConfigured()).isFalse();
    }

    @Test
    @DisplayName("没有匹配模态的启用模型：UNAVAILABLE + NO_MODEL")
    void noModel() {
        Long studyId = study("CEPH", "AI 无模型测试", "13900008603");
        ImagingAiInference inf = aiService.infer(studyId, null);
        assertThat(inf.getStatus()).isEqualTo("UNAVAILABLE");
        assertThat(inf.getErrorCode()).isEqualTo("NO_MODEL");
        assertThat(inf.getFindingsJson()).isNull();
    }

    @Test
    @DisplayName("边车可用：结论落库，纠错只追加，训练集快照不被后续纠改变动")
    void inferenceThenCorrectionChain() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/pano/caries", exchange -> {
            byte[] resp = ("{\"findings\":{\"lesions\":[{\"tooth\":\"36\",\"label\":\"龋\"}]},"
                    + "\"confidence\":0.87}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (var out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.start();
        aiProperties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        try {
            model("PANO_CARIES", "1.0.0", "PANORAMIC");
            Long studyId = study("PANORAMIC", "AI 推理测试", "13900008604");

            ImagingAiInference inf = aiService.infer(studyId, null);
            assertThat(inf.getStatus()).isEqualTo("SUCCESS");
            assertThat(inf.getFindingsJson()).contains("\"tooth\":\"36\"");
            assertThat(inf.getConfidence()).isEqualByComparingTo(new BigDecimal("0.8700"));
            assertThat(inf.getLatencyMs()).isNotNull();
            assertThat(inf.getErrorCode()).isNull();
            assertThat(aiService.status().sidecarConfigured()).isTrue();

            ImagingCorrection first = aiService.correct(inf.getId(),
                    new CorrectionCommand("{\"lesions\":[],\"doctor\":\"确认无龋\"}", "AI 误报"));
            // before 必须是 AI 原始结论，纠错链才能从源头回放
            assertThat(first.getBeforeJson()).isEqualTo(inf.getFindingsJson());
            assertThat(first.getAfterJson()).contains("确认无龋");

            ImagingCorrection second = aiService.correct(inf.getId(),
                    new CorrectionCommand("{\"lesions\":[{\"tooth\":\"36\"}]}", "补充牙位"));
            assertThat(second.getBeforeJson()).isEqualTo(first.getAfterJson());
            assertThat(aiService.corrections(inf.getId())).extracting(ImagingCorrection::getId)
                    .containsExactly(first.getId(), second.getId());

            List<ImagingTrainSample> samples = aiService.exportSamples(List.of(inf.getId()), "v46 首轮");
            assertThat(samples).hasSize(1);
            ImagingTrainSample sample = samples.get(0);
            assertThat(sample.getCorrectionId()).isEqualTo(second.getId());
            assertThat(sample.getSnapshotJson())
                    .contains("\"imageType\":\"PANORAMIC\"")
                    .contains("\"modelCode\":\"PANO_CARIES\"")
                    .contains("\"lesions\":[{\"tooth\":\"36\"}]");

            // 导出之后再纠错，历史快照保持只读
            aiService.correct(inf.getId(), new CorrectionCommand("{\"lesions\":[]}", "再次修正"));
            ImagingTrainSample reloaded = sampleMapper.selectById(sample.getId());
            assertThat(reloaded.getSnapshotJson()).isEqualTo(sample.getSnapshotJson());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("非 SUCCESS 的推理不能纠正、不能导出")
    void onlySuccessfulInferenceCanBeCorrected() {
        model("PANO_CARIES", "1.0.0", "PANORAMIC");
        Long studyId = study("PANORAMIC", "AI 兜底测试", "13900008605");
        ImagingAiInference inf = aiService.infer(studyId, null);
        assertThat(inf.getStatus()).isEqualTo("UNAVAILABLE");

        assertThatThrownBy(() -> aiService.correct(inf.getId(),
                new CorrectionCommand("{\"lesions\":[]}", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("没有可纠正");
        assertThatThrownBy(() -> aiService.exportSamples(List.of(inf.getId()), null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("没有可作为样本");
    }

    @Test
    @DisplayName("跨门店看不到别人的模型，也不能拿别人的模型推理")
    void tenantIsolation() {
        ImagingModel m = model("PANO_CARIES", "1.0.0", "PANORAMIC");
        Long studyId = study("PANORAMIC", "AI 隔离测试", "13900008606");

        TenantContext.set(1003L);
        try {
            assertThat(aiService.models()).isEmpty();
            assertThatThrownBy(() -> aiService.infer(studyId, null))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("影像不存在");
            assertThatThrownBy(() -> aiService.disableModel(m.getId()))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("模型不存在");
        } finally {
            TenantContext.set(TENANT);
        }
    }
}
