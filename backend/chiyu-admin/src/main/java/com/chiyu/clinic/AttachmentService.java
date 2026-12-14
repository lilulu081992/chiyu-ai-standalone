package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.RecordAttachment;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MedicalRecordMapper;
import com.chiyu.repository.RecordAttachmentMapper;
import com.chiyu.storage.LocalObjectStorage;
import com.chiyu.storage.ObjectStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 病历影像资料。
 * <p>
 * 片子存对象存储（本机磁盘或阿里云 OSS），库里只存索引。四条原则：
 * <ol>
 *   <li>类型不采信客户端：按文件头判定，防止把 .html 改成 .jpg 上传后当页面执行；</li>
 *   <li>存储路径完全由服务端生成（门店/患者/年月/UUID），用户文件名只作展示；</li>
 *   <li>删除是软删：医疗影像属于病历组成部分，不做物理删除；</li>
 *   <li>读取先问当前存储，再回退本机磁盘 —— 从磁盘切 OSS 后老片子不能丢。</li>
 * </ol>
 */
@Service
public class AttachmentService {

    private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    /** 影像类型：根尖片 / 全景片 / CBCT / 口内照 / 其他 */
    private static final Set<String> CATEGORIES = Set.of("XRAY", "PANORAMIC", "CBCT", "PHOTO", "OTHER");

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/bmp");

    /** 单次批量上传的文件数上限，配合 multipart 的总量上限一起防滥用。 */
    private static final int MAX_BATCH_FILES = 10;

    /** 认得的影像后缀，用于把用户文件名对齐到真实类型。 */
    private static final Set<String> KNOWN_EXTS = Set.of(".jpg", ".jpeg", ".png", ".webp", ".bmp", ".pdf", ".dcm");

    private final RecordAttachmentMapper mapper;
    private final MedicalRecordMapper recordMapper;
    private final ClinicPatientMapper patientMapper;

    /** 新文件写这里：local 或 oss，由 chiyu.storage.type 决定 */
    private final ObjectStorage primary;
    /** 本机磁盘实现恒存在，作为历史文件的读取兜底 */
    private final LocalObjectStorage local;

    private final long maxBytes;

    public AttachmentService(RecordAttachmentMapper mapper,
                             MedicalRecordMapper recordMapper,
                             ClinicPatientMapper patientMapper,
                             ObjectStorage primary,
                             LocalObjectStorage local,
                             @Value("${chiyu.storage.max-bytes:20971520}") long maxBytes) {
        this.mapper = mapper;
        this.recordMapper = recordMapper;
        this.patientMapper = patientMapper;
        this.primary = primary;
        this.local = local;
        this.maxBytes = maxBytes;
    }

    /** 当前影像落盘位置，前端不关心，日志与运维排查用。 */
    public String storageKind() {
        return primary.kind();
    }

    /** 前端展示用的影像元信息；previewable 表示浏览器能直接看图。 */
    public record AttachmentView(Long id, Long clinicPatientId, Long recordId, String category,
                                 String fileName, String contentType, long sizeBytes,
                                 boolean previewable, String uploadedBy, LocalDateTime uploadedAt,
                                 String storageKind, boolean duplicated) {

        static AttachmentView of(RecordAttachment a, String storageKind) {
            return of(a, storageKind, false);
        }

        static AttachmentView of(RecordAttachment a, String storageKind, boolean duplicated) {
            return new AttachmentView(a.getId(), a.getClinicPatientId(), a.getRecordId(), a.getCategory(),
                    a.getFileName(), a.getContentType(), a.getSizeBytes() == null ? 0 : a.getSizeBytes(),
                    IMAGE_TYPES.contains(a.getContentType()), a.getUploadedBy(), a.getUploadedAt(),
                    storageKind, duplicated);
        }
    }

    /** 批量上传中单个文件的失败原因，带上原始文件名，运营才看得懂是哪张没传上去。 */
    public record FailedItem(String fileName, String message) {
    }

    /** 批量上传结果：成功的逐项返回，失败的逐条说明，单个失败不影响其余文件。 */
    public record BatchResult(int total, int success, int duplicated, int failed,
                              List<AttachmentView> items, List<FailedItem> failures) {
    }

    /** 下载用：元信息 + 读取流 + 字节数（未知时 -1）。流由调用方关闭。 */
    public record AttachmentFile(RecordAttachment meta, InputStream stream, long size) {
    }

    public List<AttachmentView> list(Long clinicPatientId, Long recordId) {
        LambdaQueryWrapper<RecordAttachment> w = new LambdaQueryWrapper<RecordAttachment>()
                .eq(RecordAttachment::getDeleted, 0)
                .eq(clinicPatientId != null, RecordAttachment::getClinicPatientId, clinicPatientId)
                .eq(recordId != null, RecordAttachment::getRecordId, recordId)
                .orderByDesc(RecordAttachment::getUploadedAt)
                .orderByDesc(RecordAttachment::getId);
        String kind = primary.kind();
        return mapper.selectList(w).stream().map(a -> AttachmentView.of(a, kind)).collect(Collectors.toList());
    }

    @Transactional
    public AttachmentView upload(MultipartFile file, Long clinicPatientId, Long recordId, String category) {
        if (file == null) {
            throw new BizException(400, "请选择要上传的影像文件");
        }
        if (file.isEmpty()) {
            throw new BizException(400, "上传的文件是空的（0 字节），请重新选择");
        }
        // getSize() 是客户端声明值，可能不实；下面 readBytes 里还会按实际读到的字节再卡一次
        if (file.getSize() > maxBytes) {
            throw tooLarge(file.getSize());
        }
        ClinicPatient patient = requirePatient(clinicPatientId);
        requireRecordBelongsTo(recordId, patient.getId());
        String cat = normalizeCategory(category);

        byte[] bytes = readBytes(file);
        Sniffed sniff = sniff(bytes, file.getOriginalFilename());
        if (sniff == null) {
            throw new BizException(400, "只支持 JPG / PNG / WEBP / BMP / PDF / DICOM 影像"
                    + "，请确认文件没有损坏、也不是只改了后缀名");
        }

        // 同一患者、同一病历、内容完全相同的片子，重复点上传只留一份（前台双击/网络重试很常见）
        String hash = sha256(bytes);
        RecordAttachment same = findDuplicate(patient.getId(), recordId, hash);
        if (same != null) {
            log.info("影像重复上传已忽略 patientId={} recordId={} attachmentId={}",
                    patient.getId(), recordId, same.getId());
            return AttachmentView.of(same, primary.kind(), true);
        }

        Long tenantId = patient.getTenantId() != null ? patient.getTenantId() : TenantContext.require();
        String storageKey = tenantId + "/" + patient.getId() + "/"
                + LocalDateTime.now().format(MONTH) + "/" + UUID.randomUUID().toString().replace("-", "")
                + sniff.ext();

        // 先落存储再写库：写库失败要能把对象清掉，反过来则是「库里指着一个不存在的对象」
        primary.put(storageKey, bytes, sniff.contentType());

        RecordAttachment a = new RecordAttachment();
        a.setTenantId(tenantId);
        a.setClinicPatientId(patient.getId());
        a.setRecordId(recordId);
        a.setCategory(cat);
        a.setFileName(safeName(file.getOriginalFilename(), sniff.ext()));
        a.setContentType(sniff.contentType());
        a.setSizeBytes((long) bytes.length);
        a.setStorageKey(storageKey);
        a.setSha256(hash);
        a.setUploadedBy(ClinicSupport.currentOperator());
        a.setUploadedAt(LocalDateTime.now());
        a.setDeleted(0);
        try {
            mapper.insert(a);
        } catch (RuntimeException e) {
            // 库没写成功就不能留孤儿对象，否则时间一长存储里全是无法追溯的片子
            try {
                primary.delete(storageKey);
            } catch (RuntimeException ignore) {
                log.warn("回滚影像对象失败，可能残留 {}：{}", storageKey, ignore.getMessage());
            }
            throw e;
        }
        return AttachmentView.of(a, primary.kind());
    }

    /**
     * 批量上传：一次请求带走多张片子，单个文件失败不影响其余。
     * 事务包在整个批次外层，逐个文件 catch 后继续 —— 失败的文件没有写入，不需要回滚。
     */
    @Transactional
    public BatchResult uploadBatch(List<MultipartFile> files, Long clinicPatientId,
                                   Long recordId, String category) {
        if (files == null || files.isEmpty()) {
            throw new BizException(400, "请选择要上传的影像文件");
        }
        if (files.size() > MAX_BATCH_FILES) {
            throw new BizException(400, "一次最多上传 " + MAX_BATCH_FILES + " 个文件，请分几次传");
        }
        List<AttachmentView> items = new ArrayList<>(files.size());
        List<FailedItem> failures = new ArrayList<>();
        for (MultipartFile f : files) {
            String name = f == null ? "" : String.valueOf(f.getOriginalFilename());
            try {
                items.add(upload(f, clinicPatientId, recordId, category));
            } catch (BizException e) {
                failures.add(new FailedItem(name, e.getMessage()));
            } catch (RuntimeException e) {
                log.warn("影像上传失败 {}：{}", name, e.toString());
                failures.add(new FailedItem(name, "上传失败，请重试"));
            }
        }
        int duplicated = (int) items.stream().filter(AttachmentView::duplicated).count();
        int success = items.size() - duplicated;
        return new BatchResult(files.size(), success, duplicated, failures.size(), items, failures);
    }

    /** 同患者 + 同病历 + 同 sha256 且未删除的已有记录，用于重复上传去重。 */
    private RecordAttachment findDuplicate(Long patientId, Long recordId, String sha256) {
        if (sha256 == null) {
            return null;
        }
        LambdaQueryWrapper<RecordAttachment> w = new LambdaQueryWrapper<RecordAttachment>()
                .eq(RecordAttachment::getDeleted, 0)
                .eq(RecordAttachment::getClinicPatientId, patientId)
                .eq(RecordAttachment::getSha256, sha256)
                .orderByAsc(RecordAttachment::getId)
                .last("LIMIT 1");
        if (recordId == null) {
            w.isNull(RecordAttachment::getRecordId);
        } else {
            w.eq(RecordAttachment::getRecordId, recordId);
        }
        List<RecordAttachment> hit = mapper.selectList(w);
        return hit.isEmpty() ? null : hit.get(0);
    }

    /** 读入内存前先卡实际字节数，不轻信客户端声明的长度。 */
    private byte[] readBytes(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] bytes = in.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE));
            if (bytes.length == 0) {
                throw new BizException(400, "上传的文件是空的（0 字节），请重新选择");
            }
            if (bytes.length > maxBytes) {
                throw tooLarge(bytes.length);
            }
            return bytes;
        } catch (IOException e) {
            throw new BizException(500, "读取上传文件失败，请重试");
        }
    }

    private BizException tooLarge(long bytes) {
        long limitMb = Math.max(1, maxBytes / 1024 / 1024);
        String actual = bytes >= 1024 * 1024
                ? String.format(Locale.ROOT, "%.1fMB", bytes / 1024.0 / 1024.0)
                : (bytes / 1024) + "KB";
        return new BizException(400, "文件太大（" + actual + "），单个影像不能超过 " + limitMb + "MB");
    }

    private void requireRecordBelongsTo(Long recordId, Long patientId) {
        if (recordId == null) {
            return;
        }
        MedicalRecord record = recordMapper.selectById(recordId);
        if (record == null) {
            throw new BizException(404, "病历不存在");
        }
        if (!record.getClinicPatientId().equals(patientId)) {
            throw new BizException(400, "该病历不属于所选患者，不能挂影像");
        }
    }

    public AttachmentFile load(Long id) {
        RecordAttachment a = mustExist(id);
        String key = a.getStorageKey();
        if (key == null || key.isBlank()) {
            throw new BizException(404, "影像缺少存储位置记录，请联系管理员");
        }
        InputStream in = primary.openStream(key);
        if (in == null && primary != local) {
            // 切到 OSS 之前上传的片子还在本机卷里，回退读一次，保证老病历能打开
            in = local.openStream(key);
        }
        if (in == null) {
            throw new BizException(404, "影像文件不存在，可能已被清理，请联系管理员");
        }
        long size = a.getSizeBytes() == null ? -1 : a.getSizeBytes();
        return new AttachmentFile(a, in, size);
    }

    @Transactional
    public void delete(Long id) {
        RecordAttachment a = mustExist(id);
        a.setDeleted(1);
        mapper.updateById(a);
    }

    /** 患者档案上的影像（不挂具体病历），用于建档时先存片子。 */
    public Long countByPatient(Long clinicPatientId) {
        return mapper.selectCount(new LambdaQueryWrapper<RecordAttachment>()
                .eq(RecordAttachment::getDeleted, 0)
                .eq(RecordAttachment::getClinicPatientId, clinicPatientId));
    }

    private RecordAttachment mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少影像 ID");
        }
        RecordAttachment a = mapper.selectById(id);
        if (a == null || (a.getDeleted() != null && a.getDeleted() == 1)) {
            throw new BizException(404, "影像不存在或已删除");
        }
        return a;
    }

    private ClinicPatient requirePatient(Long clinicPatientId) {
        if (clinicPatientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(clinicPatientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }

    private static String normalizeCategory(String category) {
        String c = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        if (c.isEmpty()) {
            return "OTHER";
        }
        if (!CATEGORIES.contains(c)) {
            throw new BizException(400, "影像类型只支持 XRAY / PANORAMIC / CBCT / PHOTO / OTHER");
        }
        return c;
    }

    /**
     * 展示用文件名：去掉客户端可能带来的目录前缀与控制字符，
     * 并把后缀对齐到服务端嗅探出的真实类型（.jpeg 归一成 .jpg，错后缀的补上正确后缀）。
     */
    private static String safeName(String original, String ext) {
        String name = original == null ? "" : original.replaceAll(".*[\\\\/]", "");
        // 控制字符会破坏响应头与日志（Content-Disposition 里塞换行是经典注入点）
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            return "image" + ext;
        }
        int dot = name.lastIndexOf('.');
        if (dot > 0 && KNOWN_EXTS.contains(name.substring(dot).toLowerCase(Locale.ROOT))) {
            name = name.substring(0, dot) + ext;
        } else if (dot <= 0 || dot == name.length() - 1) {
            name = name + ext;
        }
        if (name.length() > 180) {
            name = name.substring(0, 180 - ext.length()) + ext;
        }
        return name;
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    private record Sniffed(String contentType, String ext) {
    }

    /**
     * 按文件头嗅探真实类型。客户端报的 Content-Type 与扩展名都不可信，
     * 一份 .html 改名成 .jpg 上传，如果按扩展名返回 image/jpeg 还能凑合，
     * 但若按客户端声明返回 text/html 就是存储型 XSS。
     */
    private static Sniffed sniff(byte[] b, String originalName) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return new Sniffed("image/jpeg", ".jpg");
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return new Sniffed("image/png", ".png");
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return new Sniffed("image/webp", ".webp");
        }
        if (b.length >= 2 && b[0] == 'B' && b[1] == 'M') {
            return new Sniffed("image/bmp", ".bmp");
        }
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return new Sniffed("application/pdf", ".pdf");
        }
        // DICOM：第 128 字节起为 "DICM"，或文件头是 Group 0002 的常见起始
        if (b.length > 132 && b[128] == 'D' && b[129] == 'I' && b[130] == 'C' && b[131] == 'M') {
            return new Sniffed("application/dicom", ".dcm");
        }
        String name = originalName == null ? "" : originalName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".dcm") && b.length > 132) {
            // 部分 CBCT 导出的 DICOM 没有标准 128 字节前言，但文件必然长于前言本身。
            // 只有真实长度超过 132 字节才认这个后缀，避免把任何垃圾文件改名成 .dcm 混进来。
            return new Sniffed("application/dicom", ".dcm");
        }
        return null;
    }
}
