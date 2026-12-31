package com.fecos.pricing;

import com.fecos.clients.ClientEntity;
import com.fecos.clients.ClientRepository;
import com.fecos.common.BulkFileReader;
import com.fecos.products.ProductEntity;
import com.fecos.products.ProductRepository;
import com.fecos.users.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.fecos.pricing.ClientRateImportResult.Status;

@Service
@RequiredArgsConstructor
public class ClientRateService {

    private final ClientProductRateRepository rateRepository;
    private final ClientRepository clientRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public Page<ClientProductRateResponse> list(UUID clientId, UUID productId, int page, int size) {
        UUID tenantId = currentTenantId();
        return rateRepository.search(tenantId, clientId, productId, PageRequest.of(page, size))
                .map(this::toResponse);
    }

    /** All of one client's rates — used by the Client detail Pricing tab. */
    public List<ClientProductRateResponse> forClient(UUID clientId) {
        return rateRepository.findAllByTenantIdAndClientIdAndIsDeletedFalse(currentTenantId(), clientId)
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public ClientProductRateResponse create(ClientProductRateRequest req) {
        UUID tenantId = currentTenantId();
        rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(
                tenantId, req.getClientId(), req.getProductId()).ifPresent(r -> {
            throw new IllegalArgumentException("A rate for this client and product already exists — edit it instead.");
        });
        ClientProductRateEntity e = new ClientProductRateEntity();
        e.setTenantId(tenantId);
        e.setCreatedBy(currentUserId());
        e.setClientId(req.getClientId());
        e.setProductId(req.getProductId());
        e.setRatePerGallon(req.getRatePerGallon());
        return toResponse(rateRepository.save(e));
    }

    @Transactional
    public ClientProductRateResponse update(UUID id, ClientProductRateRequest req) {
        ClientProductRateEntity e = findForTenant(id);
        // Only the rate is editable; client/product identity is fixed (change = delete + create).
        e.setRatePerGallon(req.getRatePerGallon());
        return toResponse(rateRepository.save(e));
    }

    @Transactional
    public void delete(UUID id) {
        ClientProductRateEntity e = findForTenant(id);
        e.setDeleted(true);
        rateRepository.save(e);
    }

    // ── Excel/CSV import ──────────────────────────────────────────────────────────

    /** Dry run: classify every row, write nothing. The UI shows conflicts before committing. */
    public ClientRateImportResult preview(MultipartFile file) throws Exception {
        return processImport(file, false, false, false);
    }

    /**
     * Commit the import with the user's chosen resolution.
     * @param overwriteConflicts update existing rates when the file rate differs; otherwise skip them
     * @param includeZeroRate     import rows whose rate is 0 (otherwise skipped)
     */
    @Transactional
    public ClientRateImportResult commit(MultipartFile file, boolean overwriteConflicts,
                                         boolean includeZeroRate) throws Exception {
        return processImport(file, true, overwriteConflicts, includeZeroRate);
    }

    private ClientRateImportResult processImport(MultipartFile file, boolean commit,
                                                 boolean overwriteConflicts, boolean includeZeroRate) throws Exception {
        UUID tenantId = currentTenantId();
        UUID userId = currentUserId();

        // Name → id lookups, built once. Keys are normalized (leading "*" stripped, whitespace
        // collapsed, trimmed, case-insensitive) so the sheet's "*XTO ENERGY, INC." and double-spaced
        // names still match the master. Products also key off their code, since the pricing sheet's
        // "Pricing Item" is the product code (e.g. "Biosuite 510"), not the display name.
        // A looser fallback catches the last stragglers: the sheet sometimes omits a trailing legal
        // suffix ("W.B. Rusk Oil & Gas" vs master "W.B. Rusk Oil & Gas, LLC") or punctuates
        // differently. It keys off a suffix/punctuation-stripped form, but is only consulted when the
        // exact match misses AND exactly one master collapses to that key — two distinct companies
        // that collapse together stay unmatched so we never bill the wrong account.
        Map<String, ClientEntity> clientsByName = new HashMap<>();
        Map<String, ClientEntity> clientsByLooseKey = new HashMap<>();
        Set<String> ambiguousLooseKeys = new HashSet<>();
        for (ClientEntity c : clientRepository.search(tenantId, null, null, null,
                PageRequest.of(0, Integer.MAX_VALUE)).getContent()) {
            clientsByName.putIfAbsent(normalizeName(c.getCompanyName()), c);
            String loose = looseKey(c.getCompanyName());
            if (!loose.isEmpty()) {
                ClientEntity prev = clientsByLooseKey.putIfAbsent(loose, c);
                if (prev != null && !prev.getId().equals(c.getId())) ambiguousLooseKeys.add(loose);
            }
        }
        Map<String, ProductEntity> productsByName = new HashMap<>();
        for (ProductEntity p : productRepository.findAllByTenantIdAndIsDeletedFalse(tenantId)) {
            productsByName.putIfAbsent(normalizeName(p.getName()), p);
            if (p.getProductCode() != null && !p.getProductCode().isBlank()) {
                productsByName.putIfAbsent(normalizeName(p.getProductCode()), p);
            }
        }

        List<ClientRateImportResult.Row> rows = new ArrayList<>();
        int created = 0, updated = 0, skipped = 0;
        // client|product → the rate of its first (effective) occurrence in this file.
        Map<String, BigDecimal> seenInFile = new HashMap<>();

        // Columns: companyName, productName, ratePerGallon
        List<String[]> raw = BulkFileReader.read(file);
        for (int i = 1; i < raw.size(); i++) {
            String[] row = raw.get(i);
            int rowNum = i + 1;
            String clientName = cell(row, 0);
            String productName = cell(row, 1);
            BigDecimal rate = parseRate(cell(row, 2));

            if (clientName == null) continue; // genuinely empty line

            if (productName == null) {
                rows.add(mk(rowNum, clientName, null, rate, Status.BLANK_PRODUCT, "No product — row skipped"));
                skipped++; continue;
            }
            ClientEntity client = clientsByName.get(normalizeName(clientName));
            if (client == null) {
                String loose = looseKey(clientName);
                if (!loose.isEmpty() && !ambiguousLooseKeys.contains(loose)) {
                    client = clientsByLooseKey.get(loose);
                }
            }
            if (client == null) {
                rows.add(mk(rowNum, clientName, productName, rate, Status.UNKNOWN_CLIENT,
                        "No client named \"" + clientName + "\" in this tenant"));
                skipped++; continue;
            }
            ProductEntity product = productsByName.get(normalizeName(productName));
            if (product == null) {
                rows.add(mk(rowNum, clientName, productName, rate, Status.UNKNOWN_PRODUCT,
                        "No product named \"" + productName + "\" in this tenant"));
                skipped++; continue;
            }
            if (rate == null) {
                rows.add(mk(rowNum, clientName, productName, null, Status.INVALID_RATE, "Rate is not a number"));
                skipped++; continue;
            }
            // Zero-rate is reported before the duplicate check so a zero row never hides behind
            // DUPLICATE_IN_FILE. A skipped zero row is not registered, so a later real rate for the
            // same combo still imports normally.
            if (rate.signum() == 0 && !includeZeroRate) {
                rows.add(mk(rowNum, clientName, productName, rate, Status.ZERO_RATE, "Zero rate — skipped"));
                skipped++; continue;
            }
            String key = client.getId() + "|" + product.getId();
            BigDecimal firstSeen = seenInFile.putIfAbsent(key, rate);
            if (firstSeen != null) {
                // Appeared earlier in this file. Same rate → harmless duplicate; different rate →
                // the file disagrees with itself, so surface it as a CONFLICT and never guess.
                boolean sameRate = firstSeen.compareTo(rate) == 0;
                rows.add(mk(rowNum, clientName, productName, rate,
                        sameRate ? Status.DUPLICATE_IN_FILE : Status.CONFLICT,
                        sameRate ? "Same client+product appears earlier in the file"
                                 : "Conflicts with an earlier row in the file (rate "
                                   + firstSeen.toPlainString() + ") — not imported"));
                skipped++; continue;
            }

            var existing = rateRepository.findByTenantIdAndClientIdAndProductIdAndIsDeletedFalse(
                    tenantId, client.getId(), product.getId());
            if (existing.isEmpty()) {
                if (commit) {
                    ClientProductRateEntity e = new ClientProductRateEntity();
                    e.setTenantId(tenantId);
                    e.setCreatedBy(userId);
                    e.setClientId(client.getId());
                    e.setProductId(product.getId());
                    e.setRatePerGallon(rate);
                    rateRepository.save(e);
                    created++;
                    rows.add(mk(rowNum, clientName, productName, rate, Status.CREATED, "Imported"));
                } else {
                    rows.add(mk(rowNum, clientName, productName, rate, Status.NEW, "New rate"));
                }
            } else if (existing.get().getRatePerGallon().compareTo(rate) == 0) {
                skipped++;
                rows.add(mk(rowNum, clientName, productName, rate,
                        commit ? Status.SKIPPED : Status.SAME_RATE, "Already has this rate"));
            } else {
                // Conflict: never overwrite unless the user explicitly chose to.
                if (overwriteConflicts && commit) {
                    ClientProductRateEntity e = existing.get();
                    e.setRatePerGallon(rate);
                    rateRepository.save(e);
                    updated++;
                    rows.add(mk(rowNum, clientName, productName, rate, Status.UPDATED,
                            "Rate updated (was " + existing.get().getRatePerGallon().toPlainString() + ")"));
                } else {
                    if (commit) skipped++;
                    rows.add(mk(rowNum, clientName, productName, rate,
                            commit ? Status.SKIPPED : Status.CONFLICT,
                            "Existing rate " + existing.get().getRatePerGallon().toPlainString()
                            + " differs — " + (commit ? "kept" : "choose keep or overwrite")));
                }
            }
        }

        var summary = new ClientRateImportResult.Summary(
                count(rows, Status.NEW), count(rows, Status.SAME_RATE), count(rows, Status.CONFLICT),
                count(rows, Status.DUPLICATE_IN_FILE), count(rows, Status.ZERO_RATE),
                count(rows, Status.BLANK_PRODUCT), count(rows, Status.UNKNOWN_CLIENT),
                count(rows, Status.UNKNOWN_PRODUCT), count(rows, Status.INVALID_RATE));

        return new ClientRateImportResult(!commit, rows.size(), created, updated, skipped, summary, rows);
    }

    // ── helpers ───────────────────────────────────────────────────────────────────

    private static ClientRateImportResult.Row mk(int n, String c, String p, BigDecimal r, Status st, String msg) {
        return new ClientRateImportResult.Row(n, c, p, r, st, msg);
    }

    private static int count(List<ClientRateImportResult.Row> rows, Status st) {
        return (int) rows.stream().filter(r -> r.status() == st).count();
    }

    /**
     * Normalize a client/product name for matching: drop any leading "*" markers the sheet uses,
     * collapse runs of whitespace to a single space, trim, and lowercase. Returns "" for null/blank
     * so it never matches a real name.
     */
    static String normalizeName(String s) {
        if (s == null) return "";
        String t = s.strip();
        int i = 0;
        while (i < t.length() && (t.charAt(i) == '*' || Character.isWhitespace(t.charAt(i)))) i++;
        return t.substring(i).replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /** Trailing tokens dropped by {@link #looseKey} so "...Oil & Gas, LLC" matches "...Oil & Gas". */
    private static final Set<String> LEGAL_SUFFIXES = Set.of(
            "llc", "llp", "lp", "inc", "incorporated", "corp", "corporation",
            "co", "company", "ltd", "limited", "pllc");

    /**
     * A looser match key: {@link #normalizeName}, then drop punctuation and any trailing legal-suffix
     * tokens (so "W.B. Rusk Oil & Gas, LLC" and "W.B. Rusk Oil & Gas" collapse to the same key).
     * Returns "" when nothing is left, so it never matches by accident.
     */
    static String looseKey(String s) {
        String base = normalizeName(s);
        if (base.isEmpty()) return "";
        String tokens = base.replaceAll("[^a-z0-9]+", " ").strip();
        if (tokens.isEmpty()) return "";
        String[] parts = tokens.split("\\s+");
        int end = parts.length;
        while (end > 0 && LEGAL_SUFFIXES.contains(parts[end - 1])) end--;
        return String.join(" ", Arrays.copyOfRange(parts, 0, end));
    }

    private static String cell(String[] row, int i) {
        if (row == null || i >= row.length || row[i] == null || row[i].isBlank()) return null;
        return row[i].trim();
    }

    private static BigDecimal parseRate(String s) {
        if (s == null) return null;
        try {
            return new BigDecimal(s.replace(",", "").replace("$", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private ClientProductRateResponse toResponse(ClientProductRateEntity e) {
        String clientName = clientRepository.findById(e.getClientId())
                .map(ClientEntity::getCompanyName).orElse(null);
        String productName = productRepository.findById(e.getProductId())
                .map(ProductEntity::getName).orElse(null);
        return ClientProductRateResponse.from(e, clientName, productName);
    }

    private ClientProductRateEntity findForTenant(UUID id) {
        return rateRepository.findByIdAndTenantIdAndIsDeletedFalse(id, currentTenantId())
                .orElseThrow(() -> new EntityNotFoundException("Rate not found"));
    }

    private UUID currentTenantId() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findById(UUID.fromString(userId))
                .orElseThrow(() -> new EntityNotFoundException("Current user not found"))
                .getTenantId();
    }

    private UUID currentUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
