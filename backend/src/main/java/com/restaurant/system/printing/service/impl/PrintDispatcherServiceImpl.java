package com.restaurant.system.printing.service.impl;

import com.restaurant.system.common.exception.BusinessException;
import com.restaurant.system.common.pricing.TaxCalculator;
import com.restaurant.system.kitchen.entity.KitchenTask;
import com.restaurant.system.kitchen.repository.KitchenTaskRepository;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.entity.OrderItem;
import com.restaurant.system.order.entity.OrderItemOption;
import com.restaurant.system.order.repository.OrderItemOptionRepository;
import com.restaurant.system.order.repository.OrderItemRepository;
import com.restaurant.system.order.repository.OrderRepository;
import com.restaurant.system.modules.ModuleKeys;
import com.restaurant.system.modules.StoreModuleAccessEvaluation;
import com.restaurant.system.modules.StoreModuleAccessEvaluator;
import com.restaurant.system.modules.StoreModuleCapabilityProvider;
import com.restaurant.system.modules.StoreHardwareCapabilityReadiness;
import com.restaurant.system.modules.HardwareCapabilityKeys;
import com.restaurant.system.printing.CloudPrintingGuard;
import com.restaurant.system.printing.PrintModuleCode;
import com.restaurant.system.printing.PrintJobStatus;
import com.restaurant.system.printing.PrintingMode;
import com.restaurant.system.printing.dto.OrderReprintRequest;
import com.restaurant.system.printing.dto.OrderPrintOptionResponse;
import com.restaurant.system.printing.dto.PrintRenderRequest;
import com.restaurant.system.printing.dto.PrintJobResponse;
import com.restaurant.system.printing.dto.GrabFontTestRequest;
import com.restaurant.system.printing.dto.GrabFontTestResponse;
import com.restaurant.system.printing.dto.ModuleAssignmentTestRequest;
import com.restaurant.system.printing.dto.PrinterConnectionTestRequest;
import com.restaurant.system.printing.dto.PrinterConnectionTestResponse;
import com.restaurant.system.printing.dto.PrinterEncodingTestRequest;
import com.restaurant.system.printing.dto.PrinterEncodingTestResponse;
import com.restaurant.system.printing.dto.PrinterTestRequest;
import com.restaurant.system.printing.dto.PrinterTestResponse;
import com.restaurant.system.printing.entity.PrintJob;
import com.restaurant.system.printing.entity.PrinterAssignment;
import com.restaurant.system.printing.entity.PrinterConfig;
import com.restaurant.system.printing.renderer.PrintMarkup;
import com.restaurant.system.station.service.DiningTableDisplayService;
import com.restaurant.system.printing.renderer.PrintTableDisplayFormatter;
import com.restaurant.system.printing.renderer.ReceiptRenderer;
import com.restaurant.system.printing.repository.PrintJobRepository;
import com.restaurant.system.printing.repository.PrinterAssignmentRepository;
import com.restaurant.system.printing.repository.PrinterConfigRepository;
import com.restaurant.system.printing.rules.PrintingDisplayRuleContext;
import com.restaurant.system.printing.rules.PrintingDisplayRuleService;
import com.restaurant.system.printing.semantic.HotKitchenPrintEligibilityService;
import com.restaurant.system.printing.service.PrintDispatcherService;
import com.restaurant.system.printing.service.PrintDispatchOutcome;
import com.restaurant.system.printing.service.PrintJobService;
import com.restaurant.system.printing.service.OrderDispatchOutboxService;
import com.restaurant.system.printing.service.PrinterConfigService;
import com.restaurant.system.printing.service.StorePrintingRoleRequirementService;
import com.restaurant.system.printing.transport.EscPosFontTestMode;
import com.restaurant.system.printing.transport.PrinterTransport;
import com.restaurant.system.user.entity.Store;
import com.restaurant.system.user.repository.StoreRepository;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import java.util.concurrent.Executor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PrintDispatcherServiceImpl implements PrintDispatcherService {

    private static final Logger logger = LoggerFactory.getLogger(PrintDispatcherServiceImpl.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PrinterConfigService printerConfigService;
    private final PrinterConfigRepository printerConfigRepository;
    private final PrinterAssignmentRepository printerAssignmentRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemOptionRepository orderItemOptionRepository;
    private final KitchenTaskRepository kitchenTaskRepository;
    private final StoreRepository storeRepository;
    private final List<PrinterTransport> printerTransports;
    private final Map<String, ReceiptRenderer> renderersByModuleCode;
    private final Executor taskExecutor;
    private final PrintJobService printJobService;
    private final PrintJobRepository printJobRepository;
    private final CloudPrintingGuard cloudPrintingGuard;
    private final HotKitchenPrintEligibilityService hotKitchenPrintEligibilityService;
    private final OrderDispatchOutboxService orderDispatchOutboxService;
    private final StoreModuleAccessEvaluator moduleAccessEvaluator;
    private final StoreModuleCapabilityProvider moduleCapabilityProvider;
    private final StorePrintingRoleRequirementService printingRoleRequirementService;
    private final PrintingDisplayRuleService printingDisplayRuleService;
    private final DiningTableDisplayService diningTableDisplayService;
    private final com.restaurant.system.printing.AlloProductionPrintingPolicy alloPrintingPolicy;

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.restaurant.system.delivery.ReceiptContextService receiptContexts;

    @org.springframework.beans.factory.annotation.Autowired
    private com.restaurant.system.allo.AlloCheckoutLedger alloCheckoutLedger;

    public PrintDispatcherServiceImpl(
        PrinterConfigService printerConfigService,
        PrinterConfigRepository printerConfigRepository,
        PrinterAssignmentRepository printerAssignmentRepository,
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderItemOptionRepository orderItemOptionRepository,
        KitchenTaskRepository kitchenTaskRepository,
        StoreRepository storeRepository,
        List<PrinterTransport> printerTransports,
        List<ReceiptRenderer> renderers,
        @Qualifier("printTaskExecutor") Executor taskExecutor,
        PrintJobService printJobService,
        PrintJobRepository printJobRepository,
        CloudPrintingGuard cloudPrintingGuard,
        HotKitchenPrintEligibilityService hotKitchenPrintEligibilityService,
        OrderDispatchOutboxService orderDispatchOutboxService,
        StoreModuleAccessEvaluator moduleAccessEvaluator,
        StoreModuleCapabilityProvider moduleCapabilityProvider,
        StorePrintingRoleRequirementService printingRoleRequirementService,
        PrintingDisplayRuleService printingDisplayRuleService,
        DiningTableDisplayService diningTableDisplayService,
        com.restaurant.system.printing.AlloProductionPrintingPolicy alloPrintingPolicy
    ) {
        this.printerConfigService = printerConfigService;
        this.printerConfigRepository = printerConfigRepository;
        this.printerAssignmentRepository = printerAssignmentRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderItemOptionRepository = orderItemOptionRepository;
        this.kitchenTaskRepository = kitchenTaskRepository;
        this.storeRepository = storeRepository;
        this.printerTransports = printerTransports;
        this.renderersByModuleCode = renderers.stream().collect(Collectors.toMap(ReceiptRenderer::getModuleCode, renderer -> renderer));
        this.taskExecutor = taskExecutor;
        this.printJobService = printJobService;
        this.printJobRepository = printJobRepository;
        this.cloudPrintingGuard = cloudPrintingGuard;
        this.hotKitchenPrintEligibilityService = hotKitchenPrintEligibilityService;
        this.orderDispatchOutboxService = orderDispatchOutboxService;
        this.moduleAccessEvaluator = moduleAccessEvaluator;
        this.moduleCapabilityProvider = moduleCapabilityProvider;
        this.printingRoleRequirementService = printingRoleRequirementService;
        this.printingDisplayRuleService = printingDisplayRuleService;
        this.diningTableDisplayService = diningTableDisplayService;
        this.alloPrintingPolicy = alloPrintingPolicy;
    }

    @Override
    public void dispatchAfterCommit(String moduleCode, Long storeId, Long orderId) {
        orderDispatchOutboxService.enqueue(moduleCode, storeId, orderId, null);
    }

    @Override
    public void dispatchOrderUpdateAfterCommit(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId
    ) {
        if (!supportsAutomaticUpdateTicket(moduleCode)) {
            throw new BusinessException("Only GRAB, FRONTDESK_RECEIPT, and HOT_KITCHEN support automatic update tickets");
        }
        orderDispatchOutboxService.enqueue(moduleCode, storeId, orderId, orderUpdateBatchId);
    }

    @Override
    public PrintDispatchOutcome dispatchPersistedEvent(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId,
        String sourceKey
    ) {
        requireKitchenModule(orderId, moduleCode);
        if (!printingRoleRequirementService.requirement(storeId, moduleCode).required()) {
            logger.info("Skipping persisted print event {} because Store printing role {} is disabled", sourceKey, moduleCode);
            return PrintDispatchOutcome.SKIPPED;
        }
        StoreModuleAccessEvaluation evaluation = moduleAccessEvaluator.evaluateCapability(storeId, ModuleKeys.PRINTING);
        if (!printingModuleDispatchAllowed(evaluation, storeId, moduleCode)) {
            logger.info(
                "Skipping persisted print event {} because module {} is unavailable: {}",
                sourceKey,
                evaluation.moduleKey(),
                evaluation.errorCode()
            );
            return StoreModuleAccessEvaluator.MODULE_HARDWARE_CAPABILITY_MISSING.equals(evaluation.errorCode())
                ? PrintDispatchOutcome.CAPABILITY_UNAVAILABLE
                : PrintDispatchOutcome.POLICY_BLOCKED;
        }
        doDispatch(moduleCode, storeId, orderId, orderUpdateBatchId, sourceKey);
        PrintJob job = sourceKey == null ? null : printJobRepository.findByDispatchSourceKey(sourceKey).orElse(null);
        if (job == null) {
            return PrintDispatchOutcome.SKIPPED;
        }
        if (PrintJobStatus.FAILED.equals(job.status)) {
            return PrintDispatchOutcome.FAILED;
        }
        if (PrintJobStatus.CANCELLED.equals(job.status)) {
            return PrintDispatchOutcome.POLICY_BLOCKED;
        }
        return "MOCK".equalsIgnoreCase(job.executionMode) ||
            (PrintJobStatus.PRINTED.equals(job.status)
                && PrintingMode.MOCK.equals(printerConfigService.getStorePrintingMode(storeId)))
            ? PrintDispatchOutcome.MOCK_RENDERED
            : PrintDispatchOutcome.DISPATCHED;
    }

    @Override
    public boolean hasPrintableContent(String moduleCode, Long storeId, Long orderId) {
        if (!PrintModuleCode.HOT_KITCHEN.equals(moduleCode)) {
            return true;
        }
        PrintRenderRequest renderRequest = buildRenderRequest(moduleCode, storeId, orderId);
        return hasHotKitchenContent(renderRequest);
    }

    @Override
    public boolean hasPrintableUpdateContent(String moduleCode, Long storeId, Long orderId, Long orderUpdateBatchId) {
        if (!PrintModuleCode.HOT_KITCHEN.equals(moduleCode)) {
            return true;
        }
        PrintRenderRequest renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId);
        return hasHotKitchenContent(renderRequest);
    }

    private boolean usesGrabReceipt(PrintRenderRequest request) {
        // Older HOT_KITCHEN events have no receipt context. Honor their original routing.
        return request != null && request.allo_current && request.receipt_context != null
            && PrintModuleCode.HOT_KITCHEN.equals(request.module_code);
    }

    private boolean hasHotKitchenContent(PrintRenderRequest request) {
        if (usesGrabReceipt(request)) {
            return request.receipt_context.hasNoteChange() || request.kitchen_tasks.stream()
                .anyMatch(task -> !"cancelled".equals(task.status) && request.receipt_context.includesKitchenItem(task.order_item_id));
        }
        return request != null && hotKitchenPrintEligibilityService.hasHotKitchenContent(request);
    }

    private ReceiptRenderer orderRenderer(String moduleCode, PrintRenderRequest request) {
        return renderersByModuleCode.get(usesGrabReceipt(request) ? PrintModuleCode.GRAB : moduleCode);
    }

    @Override
    public PrinterTestResponse testPrint(PrinterTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterConfig printer = printerConfigRepository.findById(request.printer_id)
            .orElseThrow(() -> new BusinessException("Printer not found"));
        if (!request.store_id.equals(printer.store_id)) {
            throw new BusinessException("Printer does not belong to store");
        }
        Store store = storeRepository.findById(request.store_id).orElseThrow(() -> new BusinessException("Store not found"));
        String printingMode = printerConfigService.getStorePrintingMode(request.store_id);
        if (PrintingMode.DISABLED.equals(printingMode)) {
            PrinterTestResponse response = new PrinterTestResponse();
            response.success = false;
            response.message = "Printing is disabled for this store.";
            return response;
        }
        PrintJob job = printJobService.createPendingJob(
            store.organization_id,
            request.store_id,
            null,
            printer.id,
            request.module_code == null || request.module_code.isBlank() ? "TEST_PRINT" : request.module_code,
            "TEST_PRINT",
            null,
            buildDiagnosticSnapshot(request.module_code == null || request.module_code.isBlank() ? "TEST_PRINT" : request.module_code, store, printingMode, "ADMIN_TEST_PRINT")
        );
        try {
            String content = buildTestPrintContent(store, printer, request.module_code,
                PrintingMode.PAD_DIRECT.equals(printingMode) && alloPrintingPolicy.allowsPadDirect(store));
            job = printJobService.attachRenderedContent(job, printer.id, content);
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                job = printJobService.markPadDirectQueued(job, printer, printer.font_size);
                PrinterTestResponse response = new PrinterTestResponse();
                response.success = PrintJobStatus.PENDING.equals(job.status);
                response.message = response.success
                    ? "Pad Direct test print job queued. Backend did not connect to the physical printer."
                    : job.error_message;
                logger.info("Queued PAD_DIRECT test print job {} for printer {} store {}", job.id, printer.id, request.store_id);
                return response;
            }
            if (!PrintingMode.MOCK.equals(printingMode) && markCloudPrivatePrinterBlocked(job, printer)) {
                PrinterTestResponse response = new PrinterTestResponse();
                response.success = false;
                response.message = cloudPrintingGuard.blockedBackendTcpMessage(printer).orElse(CloudPrintingGuard.ERROR_MESSAGE);
                return response;
            }
            job = printJobService.markPrinting(job, printer);
            if (PrintingMode.MOCK.equals(printingMode)) {
                logMockPrint("TEST_PRINT", printer, job, content);
                printJobService.markPrinted(job, printer, "Mock print succeeded - no physical printer used");
            } else {
                sendToPrinter(printer, content);
                printJobService.markPrinted(job, printer);
            }
            PrinterTestResponse response = new PrinterTestResponse();
            response.success = true;
            response.message = PrintingMode.MOCK.equals(printingMode) ? "Mock test print succeeded - no physical printer used" : "Test print sent";
            return response;
        } catch (Exception exception) {
            logger.error("Test print failed for printer {} store {}", printer.id, request.store_id, exception);
            printJobService.markFailed(job, printer, "TEST_PRINT_FAILED", exception.getMessage());
            PrinterTestResponse response = new PrinterTestResponse();
            response.success = false;
            response.message = exception.getMessage();
            return response;
        }
    }

    @Override
    public PrinterEncodingTestResponse testEncodings(PrinterEncodingTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterConfig printer = printerConfigRepository.findById(request.printer_id)
            .orElseThrow(() -> new BusinessException("Printer not found"));
        if (!request.store_id.equals(printer.store_id)) {
            throw new BusinessException("Printer does not belong to store");
        }
        Store store = storeRepository.findById(request.store_id).orElseThrow(() -> new BusinessException("Store not found"));
        boolean sendCodePage = Boolean.TRUE.equals(request.send_code_page_command);
        Integer codePage = sendCodePage ? request.escpos_code_page : null;
        String printingMode = printerConfigService.getStorePrintingMode(request.store_id);

        PrinterEncodingTestResponse response = new PrinterEncodingTestResponse();
        response.code_page_command_sent = sendCodePage;
        response.escpos_code_page = codePage;
        response.recommendation = "RP820-class ESC/POS printers usually work best with GBK first. UTF-8 often prints garbled text. GB2312 can work on some firmware, but GBK is the safer default if Chinese needs to coexist with mixed content.";
        Optional<String> cloudBlockMessage = (!PrintingMode.MOCK.equals(printingMode) && !PrintingMode.PAD_DIRECT.equals(printingMode) && !PrintingMode.DISABLED.equals(printingMode))
            ? cloudPrintingGuard.blockedBackendTcpMessage(printer)
            : Optional.empty();

        for (String encoding : Arrays.asList("UTF-8", "GBK", "GB2312")) {
            PrinterEncodingTestResponse.PrinterEncodingTestResult result = new PrinterEncodingTestResponse.PrinterEncodingTestResult();
            result.encoding = encoding;
            try {
                String content = buildEncodingTestContent(store, printer, encoding, sendCodePage, codePage);
                if (PrintingMode.DISABLED.equals(printingMode)) {
                    result.success = false;
                    result.message = "Store printing is disabled.";
                } else if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                    result.success = false;
                    result.message = "Pad Direct mode requires running encoding tests from the Android Pad on the store LAN.";
                } else if (PrintingMode.MOCK.equals(printingMode)) {
                    logMockPrint("ENCODING_TEST_" + encoding, printer, null, content);
                    result.success = true;
                    result.message = "Mock encoding test succeeded - no physical printer used";
                } else if (cloudBlockMessage.isPresent()) {
                    result.success = false;
                    result.message = cloudBlockMessage.get();
                } else {
                    sendToPrinter(
                        printer,
                        content,
                        encoding,
                        codePage
                    );
                    result.success = true;
                    result.message = "Test ticket sent";
                }
            } catch (Exception exception) {
                logger.error("Encoding test print failed for printer {} store {} encoding {}", printer.id, request.store_id, encoding, exception);
                result.success = false;
                result.message = exception.getMessage();
            }
            response.results.add(result);
        }
        response.success = response.results.stream().allMatch(result -> result.success);
        return response;
    }

    @Override
    public GrabFontTestResponse testGrabFontModes(GrabFontTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterConfig printer = printerConfigRepository.findById(request.printer_id)
            .orElseThrow(() -> new BusinessException("Printer not found"));
        if (!request.store_id.equals(printer.store_id)) {
            throw new BusinessException("Printer does not belong to store");
        }

        GrabFontTestResponse response = new GrabFontTestResponse();
        String printingMode = printerConfigService.getStorePrintingMode(request.store_id);
        Optional<String> cloudBlockMessage = (!PrintingMode.MOCK.equals(printingMode) && !PrintingMode.PAD_DIRECT.equals(printingMode) && !PrintingMode.DISABLED.equals(printingMode))
            ? cloudPrintingGuard.blockedBackendTcpMessage(printer)
            : Optional.empty();
        for (EscPosFontTestMode mode : EscPosFontTestMode.values()) {
            GrabFontTestResponse.GrabFontTestResult result = new GrabFontTestResponse.GrabFontTestResult();
            result.test_mode = mode.label;
            result.command_bytes = mode.activateHex();
            try {
                logger.info(
                    "Running GRAB font size diagnostic: mode={} activate={} reset={} printer_ip={} printer_port={}",
                    mode.label,
                    mode.activateHex(),
                    mode.resetHex(),
                    printer.ip_address,
                    printer.port
                );
                if (PrintingMode.DISABLED.equals(printingMode)) {
                    result.success = false;
                    result.message = "Store printing is disabled.";
                } else if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                    result.success = false;
                    result.message = "Pad Direct mode requires running GRAB font diagnostics from the Android Pad on the store LAN.";
                } else if (PrintingMode.MOCK.equals(printingMode)) {
                    logMockPrint("GRAB_FONT_TEST_" + mode.label, printer, null, String.join("\n", List.of(
                        mode.label,
                        "GRAB TICKET",
                        "黄瓜 x1",
                        "炸春卷 x1",
                        "大二(S) | 走香 走牛 +蛋 +葱"
                    )));
                    result.success = true;
                    result.message = "Mock font test succeeded - no physical printer used";
                } else if (cloudBlockMessage.isPresent()) {
                    result.success = false;
                    result.message = cloudBlockMessage.get();
                } else {
                    sendDiagnosticGrabTicket(printer, mode);
                    result.success = true;
                    result.message = "Diagnostic ticket sent";
                }
            } catch (Exception exception) {
                logger.error(
                    "GRAB font size diagnostic failed: mode={} activate={} reset={} printer_ip={} printer_port={}",
                    mode.label,
                    mode.activateHex(),
                    mode.resetHex(),
                    printer.ip_address,
                    printer.port,
                    exception
                );
                result.success = false;
                result.message = exception.getMessage();
            }
            response.results.add(result);
        }
        response.success = response.results.stream().allMatch(result -> result.success);
        return response;
    }

    @Override
    public PrinterTestResponse testCurrentFontSize(PrinterTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterConfig printer = printerConfigRepository.findById(request.printer_id)
            .orElseThrow(() -> new BusinessException("Printer not found"));
        if (!request.store_id.equals(printer.store_id)) {
            throw new BusinessException("Printer does not belong to store");
        }
        Store store = storeRepository.findById(request.store_id).orElseThrow(() -> new BusinessException("Store not found"));
        PrinterTestResponse response = new PrinterTestResponse();
        String printingMode = printerConfigService.getStorePrintingMode(request.store_id);
        try {
            String content = buildCurrentFontSizeTestContent(store, printer);
            if (PrintingMode.DISABLED.equals(printingMode)) {
                response.success = false;
                response.message = "Store printing is disabled.";
                return response;
            }
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                response.success = false;
                response.message = "Pad Direct mode requires running font size tests from the Android Pad on the store LAN.";
                return response;
            }
            if (PrintingMode.MOCK.equals(printingMode)) {
                logMockPrint("FONT_SIZE_TEST", printer, null, content);
            } else if (cloudPrintingGuard.blockedBackendTcpMessage(printer).isPresent()) {
                response.success = false;
                response.message = cloudPrintingGuard.blockedBackendTcpMessage(printer).get();
                return response;
            } else {
                sendToPrinter(printer, content);
            }
            response.success = true;
            response.message = PrintingMode.MOCK.equals(printingMode) ? "Mock current font size test succeeded - no physical printer used" : "Current font size test sent";
            return response;
        } catch (Exception exception) {
            logger.error("Current font size test failed for printer {} store {}", printer.id, request.store_id, exception);
            response.success = false;
            response.message = exception.getMessage();
            return response;
        }
    }

    @Override
    public PrinterTestResponse testAssignedModulePrint(ModuleAssignmentTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterTestResponse response = new PrinterTestResponse();
        try {
            String printingMode = printerConfigService.getStorePrintingMode(request.store_id);
            if (PrintingMode.DISABLED.equals(printingMode)) {
                response.success = false;
                response.message = "Store printing is disabled.";
                return response;
            }

            if (request.module_code == null || request.module_code.isBlank()) {
                response.success = false;
                response.message = "module_code is required.";
                return response;
            }
            if (!printingRoleRequirementService.requirement(request.store_id, request.module_code).required()) {
                response.success = false;
                response.message = "Printing role is disabled for this Store: " + request.module_code + ".";
                return response;
            }

            Optional<PrinterAssignment> assignmentOptional = printerAssignmentRepository.findByStoreIdAndModuleCode(request.store_id, request.module_code);
            if (!PrintingMode.MOCK.equals(printingMode) && assignmentOptional.isEmpty()) {
                response.success = false;
                response.message = "No printer assignment exists for module " + request.module_code + ".";
                return response;
            }

            PrinterAssignment assignment = assignmentOptional.orElse(null);
            if (!PrintingMode.MOCK.equals(printingMode) && !Boolean.TRUE.equals(assignment.enabled)) {
                response.success = false;
                response.message = "Printer assignment is disabled for module " + request.module_code + ".";
                return response;
            }
            if (!PrintingMode.MOCK.equals(printingMode) && assignment.printer_id == null) {
                response.success = false;
                response.message = "No printer is assigned to module " + request.module_code + ".";
                return response;
            }

            PrinterConfig printer = PrintingMode.MOCK.equals(printingMode)
                ? null
                : printerConfigRepository.findById(assignment.printer_id)
                    .orElseThrow(() -> new BusinessException("Assigned printer not found"));
            if (printer != null && !Boolean.TRUE.equals(printer.enabled)) {
                response.success = false;
                response.message = "Assigned printer is disabled for module " + request.module_code + ".";
                return response;
            }

            String content = buildAssignedModuleTestContent(
                request.store_id,
                request.module_code,
                printer == null ? null : resolveEffectiveFontSize(assignment, printer)
            );
            Store store = storeRepository.findById(request.store_id).orElseThrow(() -> new BusinessException("Store not found"));
            PrintJob job = printJobService.createPendingJob(
                store.organization_id,
                request.store_id,
                null,
                printer == null ? null : printer.id,
                request.module_code,
                request.module_code + "_TEST",
                null,
                buildDiagnosticSnapshot(request.module_code, store, printingMode, "ADMIN_MODULE_TEST_PRINT")
            );
            job = printJobService.attachRenderedContent(job, printer == null ? null : printer.id, content);
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                job = printJobService.markPadDirectQueued(job, printer, resolveEffectiveFontSize(assignment, printer));
                response.success = PrintJobStatus.PENDING.equals(job.status);
                response.message = response.success
                    ? "Pad Direct " + request.module_code + " test print job queued. Backend did not connect to the physical printer."
                    : job.error_message;
                logger.info("Queued PAD_DIRECT module test print job {} module {} store {}", job.id, request.module_code, request.store_id);
                return response;
            }
            if (!PrintingMode.MOCK.equals(printingMode) && markCloudPrivatePrinterBlocked(job, printer)) {
                response.success = false;
                response.message = cloudPrintingGuard.blockedBackendTcpMessage(printer).orElse(CloudPrintingGuard.ERROR_MESSAGE);
                return response;
            }
            job = printJobService.markPrinting(job, printer);
            if (PrintingMode.MOCK.equals(printingMode)) {
                logMockPrint(request.module_code, printer, job, content);
                printJobService.markPrinted(job, printer, "Mock print succeeded - no physical printer used");
            } else {
                sendToPrinter(printer, content, resolveEffectiveFontSize(assignment, printer));
                printJobService.markPrinted(job, printer);
            }
            response.success = true;
            response.message = PrintingMode.MOCK.equals(printingMode)
                ? "Mock " + request.module_code + " test print succeeded - no physical printer used."
                : "Sent " + request.module_code + " test print to " + printer.name + " (" + printer.ip_address + ":" + printer.port + ").";
            return response;
        } catch (Exception exception) {
            logger.error("Assigned module test print failed for module {} store {}", request.module_code, request.store_id, exception);
            response.success = false;
            response.message = exception.getMessage();
            return response;
        }
    }

    private void doDispatch(String moduleCode, Long storeId, Long orderId, Long orderUpdateBatchId) {
        doDispatch(moduleCode, storeId, orderId, orderUpdateBatchId, null);
    }

    private void doDispatch(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId,
        String dispatchSourceKey
    ) {
        PrintJob job = null;
        PrinterConfig printer = null;
        PrintRenderRequest renderRequest = null;
        PrintingDisplayRuleContext ruleContext = null;
        String preRenderedContent = null;
        try {
            if (dispatchSourceKey != null && printJobRepository.findByDispatchSourceKey(dispatchSourceKey).isPresent()) {
                logger.info("Skipping already-dispatched persisted print event {}", dispatchSourceKey);
                return;
            }
            Store store = storeRepository.findById(storeId).orElse(null);
            if (store == null) {
                throw new BusinessException("Store not found: " + storeId);
            }
            ruleContext = printingDisplayRuleService.activeContext(storeId);
            StoreModuleAccessEvaluation evaluation = moduleAccessEvaluator.evaluateCapability(storeId, ModuleKeys.PRINTING);
            if (!printingModuleDispatchAllowed(evaluation, storeId, moduleCode)) {
                logger.info(
                    "Skipping print dispatch before job creation for module {} store {} order {} because {}",
                    moduleCode,
                    storeId,
                    orderId,
                    evaluation.errorCode()
                );
                return;
            }
            String printingMode = printerConfigService.getStorePrintingMode(storeId);
            if (PrintModuleCode.HOT_KITCHEN.equals(moduleCode)) {
                renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
                if (renderRequest == null) {
                    logger.warn(
                        "Skipping HOT_KITCHEN print before job creation because no render data was available for store {} order {} batch {}",
                        storeId,
                        orderId,
                        orderUpdateBatchId
                    );
                    return;
                }
                if (!hasHotKitchenContent(renderRequest)) {
                    logger.info(
                        "Skipping HOT_KITCHEN print before job creation because order {} batch {} has no hot kitchen content",
                        orderId,
                        orderUpdateBatchId
                    );
                    return;
                }
            }
            if (renderRequest == null && receiptContexts != null && "ALLO_NOUILLES_TEST".equals(store.code)) {
                renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
            }
            if (orderUpdateBatchId != null || (renderRequest != null && renderRequest.receipt_context != null)) {
                ReceiptRenderer updateRenderer = orderRenderer(moduleCode, renderRequest);
                if (updateRenderer != null) {
                    if (renderRequest == null) {
                        renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
                    }
                    if (renderRequest == null) {
                        logger.warn(
                            "Skipping update print before job creation because no render data was available for module {} store {} order {} batch {}",
                            moduleCode,
                            storeId,
                            orderId,
                            orderUpdateBatchId
                        );
                        return;
                    }
                    try {
                        preRenderedContent = updateRenderer.render(renderRequest);
                    } catch (RuntimeException exception) {
                        preRenderedContent = null;
                        logger.warn(
                            "Pre-render check failed for module {} order {} batch {}; creating a print job so the render failure remains visible",
                            moduleCode,
                            orderId,
                            orderUpdateBatchId,
                            exception
                        );
                    }
                    if (preRenderedContent != null && preRenderedContent.isBlank()) {
                        logger.info(
                            "Skipping update print before job creation because module {} order {} batch {} has no printable content",
                            moduleCode,
                            orderId,
                            orderUpdateBatchId
                        );
                        return;
                    }
                }
            }
            String payloadSnapshot = buildPayloadSnapshot(
                moduleCode,
                storeId,
                orderId,
                orderUpdateBatchId == null ? "ORDER_SUBMIT" : "ORDER_UPDATE_BATCH"
            );
            if (receiptContexts != null) {
                if (renderRequest == null) renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
                payloadSnapshot = receiptContexts.withContext(payloadSnapshot, renderRequest == null ? null : renderRequest.receipt_context);
            }
            job = dispatchSourceKey == null
                ? printJobService.createPendingJob(
                    store.organization_id,
                    storeId,
                    orderId,
                    orderUpdateBatchId,
                    null,
                    moduleCode,
                    orderUpdateBatchId == null ? moduleCode : moduleCode + "_UPDATE",
                    null,
                    payloadSnapshot
                )
                : printJobService.createPendingJob(
                    store.organization_id,
                    storeId,
                    orderId,
                    orderUpdateBatchId,
                    null,
                    moduleCode,
                    orderUpdateBatchId == null ? moduleCode : moduleCode + "_UPDATE",
                    null,
                    payloadSnapshot,
                    dispatchSourceKey
                );
            logger.info("Created print job {} for module {} store {} order {}", job.id, moduleCode, storeId, orderId);

            if (PrintingMode.DISABLED.equals(printingMode)) {
                printJobService.markCancelled(job, null, "PRINTING_DISABLED", "Store printing is disabled");
                logger.info("Print job {} cancelled because printing is disabled", job.id);
                return;
            }

            PrinterAssignment assignment = printerAssignmentRepository
                .findByStoreIdAndModuleCode(storeId, moduleCode)
                .orElse(null);
            if (!PrintingMode.MOCK.equals(printingMode)) {
                if (assignment == null) {
                    printJobService.markFailed(job, null, "ASSIGNMENT_MISSING", "No printer assignment exists for module " + moduleCode);
                    logger.warn("Print job {} failed because assignment is missing for module {} store {}", job.id, moduleCode, storeId);
                    return;
                }
                if (!Boolean.TRUE.equals(assignment.enabled) || assignment.printer_id == null) {
                    printJobService.markFailed(job, null, "ASSIGNMENT_DISABLED", "Printer assignment is disabled or missing printer for module " + moduleCode);
                    logger.warn("Print job {} failed because assignment is disabled or missing printer", job.id);
                    return;
                }

                printer = requirePrinterForStore(assignment.printer_id, storeId);
                if (!Boolean.TRUE.equals(printer.enabled)) {
                    job = printJobService.attachRenderedContent(job, printer.id, null);
                    printJobService.markFailed(job, printer, "PRINTER_DISABLED", "Assigned printer is disabled");
                    logger.warn("Print job {} failed because printer {} is disabled", job.id, printer.id);
                    return;
                }
            }

            if (renderRequest == null) {
                renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
            }
            if (renderRequest == null) {
                job = printJobService.attachRenderedContent(job, printer == null ? null : printer.id, null);
                printJobService.markFailed(job, printer, "RENDER_DATA_MISSING", "No render data was available");
                logger.warn("Print job {} failed because no render data was available", job.id);
                return;
            }
            ReceiptRenderer renderer = orderRenderer(moduleCode, renderRequest);
            if (renderer == null) {
                job = printJobService.attachRenderedContent(job, printer == null ? null : printer.id, null);
                printJobService.markFailed(job, printer, "RENDERER_MISSING", "No renderer is registered for module " + moduleCode);
                logger.warn("Print job {} failed because renderer is missing for module {}", job.id, moduleCode);
                return;
            }
            String content = preRenderedContent != null ? preRenderedContent : renderer.render(renderRequest);
            if (content == null || content.isBlank()) {
                job = printJobService.attachRenderedContent(job, printer == null ? null : printer.id, content);
                printJobService.markFailed(job, printer, "RENDERED_CONTENT_BLANK", "Rendered content was blank");
                logger.warn("Print job {} failed because rendered content was blank", job.id);
                return;
            }

            job = printJobService.attachRenderedContent(
                job,
                printer == null ? null : printer.id,
                content,
                ruleContext == null ? null : ruleContext.revisionId(),
                ruleContext == null ? null : ruleContext.activeFingerprintOrDefault()
            );
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                job = printJobService.markPadDirectQueued(job, printer, resolveEffectiveFontSize(assignment, printer));
                int copies = resolveCopyCount(moduleCode, assignment, renderRequest.order);
                logger.info(
                    "PAD_DIRECT queued print job {} module {} store {} order {} printer {} copies {}. Backend did not connect to printer.",
                    job.id,
                    moduleCode,
                    storeId,
                    orderId,
                    printer.id,
                    copies
                );
                return;
            }
            if (!PrintingMode.MOCK.equals(printingMode) && markCloudPrivatePrinterBlocked(job, printer)) {
                logger.warn(
                    "Blocked cloud private printer connection for print job {} module {} store {} order {} printer {}",
                    job.id,
                    moduleCode,
                    storeId,
                    orderId,
                    printer.id
                );
                return;
            }
            job = printJobService.markPrinting(job, printer);
            logger.info(
                "Dispatching print job {} module {} store {} order {} to printer {}",
                job.id,
                moduleCode,
                storeId,
                orderId,
                printer == null ? "ENDPOINT_FREE_MOCK" : printer.id
            );
            int copies = resolveCopyCount(moduleCode, assignment, renderRequest.order);
            for (int copyIndex = 0; copyIndex < copies; copyIndex++) {
                if (PrintingMode.MOCK.equals(printingMode)) {
                    logMockPrint(moduleCode, printer, job, content);
                } else {
                    sendToPrinter(printer, content, resolveEffectiveFontSize(assignment, printer));
                }
            }
            if (PrintingMode.MOCK.equals(printingMode)) {
                printJobService.markPrinted(job, printer, "Mock print succeeded - no physical printer used");
                logger.info("Mock rendered module {} for store {} order {} without physical printer copies {}", moduleCode, storeId, orderId, copies);
            } else {
                printJobService.markPrinted(job, printer);
                logger.info("Printed module {} for store {} order {} using printer {} copies {}", moduleCode, storeId, orderId, printer.id, copies);
            }
        } catch (Exception exception) {
            if (job != null) {
                printJobService.markFailed(job, printer, "DISPATCH_ERROR", exception.getMessage());
            }
            logger.error("Print dispatch failed for module {} store {} order {}", moduleCode, storeId, orderId, exception);
            if (job == null) {
                throw exception instanceof RuntimeException runtimeException
                    ? runtimeException
                    : new IllegalStateException("Print dispatch failed before print job creation", exception);
            }
        }
    }

    private void requireKitchenModule(Long orderId, String module) {
        if (orderId == null) return;
        Order order = orderRepository.findExistingById(orderId);
        if (order != null && order.kitchenMirror()
                && !Set.of(PrintModuleCode.GRAB, PrintModuleCode.HOT_KITCHEN).contains(module))
            throw new BusinessException("Kitchen mirror allows only GRAB / HOT_KITCHEN");
    }

    @Override
    public PrintJobResponse reprintJob(Long jobId, Long requestedByUserId) {
        PrintJob source = printJobService.requireJob(jobId);
        requireKitchenModule(source.order_id, source.module_code);
        PrintJob job = source;
        requirePrintingModule(job.store_id);
        String printingMode = printerConfigService.getStorePrintingMode(job.store_id);
        if (PrintingMode.DISABLED.equals(printingMode)) {
            throw new BusinessException("Store printing is disabled");
        }
        if (!printingRoleRequirementService.requirement(job.store_id, job.module_code).required()) {
            throw new BusinessException("Store printing role is disabled: " + job.module_code);
        }
        PrinterConfig printer = PrintingMode.MOCK.equals(printingMode) ? null : requirePrinterForJob(job);
        job = printJobService.createPendingJob(source.organization_id, source.store_id, source.order_id,
            source.order_update_batch_id, printer == null ? null : printer.id, source.module_code,
            source.receipt_type, requestedByUserId, source.payload_snapshot);
        job.reprintSourceJobId = source.id;
        job.printingRuleRevisionId = source.printingRuleRevisionId;
        job.printingRuleFingerprint = source.printingRuleFingerprint;
        printJobRepository.save(job);
        try {
            boolean originalCopy = com.restaurant.system.delivery.ReceiptContextService.hasContext(source);
            boolean templateCopy = com.restaurant.system.delivery.ReceiptArtifact.isTemplateJob(source);
            originalCopy = originalCopy || templateCopy && com.restaurant.system.delivery.ReceiptArtifact.present(source);
            if ((originalCopy || templateCopy) && !PrintingMode.MOCK.equals(printingMode)) {
                if (!PrintingMode.PAD_DIRECT.equals(printingMode)) throw new BusinessException("ALLO_RECEIPT_TEST_MOCK_ONLY");
                com.restaurant.system.delivery.ReceiptArtifact.requirePadSourceJob(source);
                originalCopy = true;
            }
            if (originalCopy && (source.rendered_text_snapshot == null || source.rendered_text_snapshot.isBlank()
                    || source.escposPayloadBase64 == null || source.escposPayloadBase64.isBlank()))
                throw new BusinessException("RECEIPT_ORIGINAL_ARTIFACT_MISSING");
            String content = source.rendered_text_snapshot;
            PrinterAssignment assignment = printerAssignmentRepository.findByStoreIdAndModuleCode(job.store_id, job.module_code).orElse(null);
            if (content == null || content.isBlank()) {
                PrintingDisplayRuleContext context = printingDisplayRuleService.contextForJob(source);
                content = renderOrderContent(job.module_code, job.store_id, job.order_id, null, context);
                job = printJobService.attachRenderedContent(
                    job,
                    printer == null ? null : printer.id,
                    content,
                    context.revisionId(),
                    context.activeFingerprintOrDefault()
                );
            } else {
                Order originalOrder = orderRepository.findExistingById(source.order_id);
                if (!originalCopy && Set.of(PrintModuleCode.GRAB, PrintModuleCode.FRONTDESK_RECEIPT, PrintModuleCode.HOT_KITCHEN)
                        .contains(source.module_code) && PrintTableDisplayFormatter.isDineIn(originalOrder)) {
                    content = PrintMarkup.withTopFeed(content);
                }
                job = printJobService.attachRenderedContent(job, printer == null ? null : printer.id, content);
            }
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                job = printJobService.markPadDirectQueued(job, printer, resolveEffectiveFontSize(assignment, printer));
                logger.info("PAD_DIRECT queued new print job {} reprinting source {}", job.id, source.id);
                return printJobService.toResponse(job);
            }
            job.requested_by_user_id = requestedByUserId;
            if (!PrintingMode.MOCK.equals(printingMode) && markCloudPrivatePrinterBlocked(job, printer)) {
                return printJobService.toResponse(job);
            }
            job = printJobService.markPrinting(job, printer);
            logger.info("Manual reprint requested for print job {} by user {}", job.id, requestedByUserId);
            if (PrintingMode.MOCK.equals(printingMode)) {
                logMockPrint(job.module_code, printer, job, content);
                return printJobService.toResponse(printJobService.markPrinted(job, printer, "Mock print succeeded - no physical printer used"));
            }
            if (deferManualRealTransport(job, printer, content, resolveEffectiveFontSize(assignment, printer)))
                return printJobService.toResponse(job);
            sendToPrinter(printer, content, resolveEffectiveFontSize(assignment, printer));
            return printJobService.toResponse(printJobService.markPrinted(job, printer));
        } catch (Exception exception) {
            logger.error("Manual reprint failed for print job {}", jobId, exception);
            return printJobService.toResponse(printJobService.markFailed(job, printer, "REPRINT_FAILED", exception.getMessage()));
        }
    }

    @Override
    public PrintJobResponse reprintOrder(Long orderId, OrderReprintRequest request, Long requestedByUserId) {
        Order order = orderRepository.findExistingById(orderId);
        if (order == null) {
            throw new BusinessException("Order not found");
        }
        Store store = storeRepository.findById(order.store_id).orElseThrow(() -> new BusinessException("Store not found"));
        requirePrintingModule(order.store_id);
        String printingMode = printerConfigService.getStorePrintingMode(order.store_id);
        if (PrintingMode.DISABLED.equals(printingMode)) {
            throw new BusinessException("Store printing is disabled");
        }
        String moduleCode = normalizeReceiptType(request == null ? null : request.receipt_type);
        requireKitchenModule(orderId, moduleCode);
        if (!printingRoleRequirementService.requirement(order.store_id, moduleCode).required()) {
            throw new BusinessException("Store printing role is disabled: " + moduleCode);
        }
        if (PrintModuleCode.HOT_KITCHEN.equals(moduleCode) && !hasPrintableContent(moduleCode, order.store_id, order.id)) {
            throw new BusinessException("Order has no HOT_KITCHEN content to reprint");
        }
        if (receiptContexts != null && !alloPrintingPolicy.allowsPadDirect(store)) {
            var candidates = printJobRepository.findAllByStoreIdAndOrderId(order.store_id, orderId).stream()
                .filter(j -> moduleCode.equals(j.module_code) && j.order_update_batch_id == null && j.reprintSourceJobId == null
                    && com.restaurant.system.delivery.ReceiptContextService.hasContext(j)).toList();
            if (!candidates.isEmpty()) {
                if (orderItemRepository.findAllByOrderId(orderId).stream()
                        .anyMatch(item -> item.order_update_batch_id != null))
                    throw new BusinessException("RECEIPT_USE_ORIGINAL_JOB_REPRINT: Select the original tickets in Print Center; this order has added batches.");
                return reprintJob(candidates.get(candidates.size()-1).id, requestedByUserId);
            }
            if (receiptContexts.enabled(store,moduleCode)) throw new BusinessException("RECEIPT_ORIGINAL_ARTIFACT_MISSING");
        }
        PrinterAssignment assignment = printerAssignmentRepository.findByStoreIdAndModuleCode(order.store_id, moduleCode).orElse(null);
        PrinterConfig printer = PrintingMode.MOCK.equals(printingMode)
            ? null
            : request != null && request.printer_id != null
                ? requirePrinterForStore(request.printer_id, order.store_id)
                : requireAssignedPrinter(order.store_id, moduleCode, assignment);

        PrintJob job = printJobService.createPendingJob(
            store.organization_id,
            order.store_id,
            order.id,
            printer == null ? null : printer.id,
            moduleCode,
            moduleCode,
            requestedByUserId,
            buildPayloadSnapshot(moduleCode, order.store_id, order.id, "ORDER_CENTER_REPRINT")
        );
        try {
            if (printer != null && !Boolean.TRUE.equals(printer.enabled)) {
                return printJobService.toResponse(printJobService.markFailed(job, printer, "PRINTER_DISABLED", "Selected printer is disabled"));
            }
            PrintingDisplayRuleContext historicalContext = printingDisplayRuleService.historicalContextForOrder(order.store_id, order.id, moduleCode);
            String content = renderOrderContent(moduleCode, order.store_id, order.id, null, historicalContext);
            job = printJobService.attachRenderedContent(
                job,
                printer == null ? null : printer.id,
                content,
                historicalContext.revisionId(),
                historicalContext.activeFingerprintOrDefault()
            );
            if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
                job = printJobService.markPadDirectQueued(job, printer, resolveEffectiveFontSize(assignment, printer));
                logger.info("PAD_DIRECT queued order reprint job {} order {} module {}", job.id, orderId, moduleCode);
                return printJobService.toResponse(job);
            }
            if (!PrintingMode.MOCK.equals(printingMode) && markCloudPrivatePrinterBlocked(job, printer)) {
                return printJobService.toResponse(job);
            }
            job = printJobService.markPrinting(job, printer);
            logger.info("Order reprint requested for order {} module {} print job {} by user {}", orderId, moduleCode, job.id, requestedByUserId);
            if (PrintingMode.MOCK.equals(printingMode)) {
                logMockPrint(moduleCode, printer, job, content);
                return printJobService.toResponse(printJobService.markPrinted(job, printer, "Mock print succeeded - no physical printer used"));
            }
            if (deferManualRealTransport(job, printer, content, resolveEffectiveFontSize(assignment, printer)))
                return printJobService.toResponse(job);
            sendToPrinter(printer, content, resolveEffectiveFontSize(assignment, printer));
            return printJobService.toResponse(printJobService.markPrinted(job, printer));
        } catch (Exception exception) {
            logger.error("Order reprint failed for order {} module {} print job {}", orderId, moduleCode, job.id, exception);
            return printJobService.toResponse(printJobService.markFailed(job, printer, "ORDER_REPRINT_FAILED", exception.getMessage()));
        }
    }

    @Override
    public List<OrderPrintOptionResponse> getOrderPrintOptions(Long orderId) {
        Order order = orderRepository.findExistingById(orderId);
        if (order == null) {
            throw new BusinessException("Order not found");
        }
        StoreModuleAccessEvaluation evaluation = moduleAccessEvaluator.evaluateCapability(order.store_id, ModuleKeys.PRINTING);
        boolean storeEnabled = printerConfigService.isPrintingEnabled(order.store_id);
        String printingMode = printerConfigService.getStorePrintingMode(order.store_id);
        return renderersByModuleCode.keySet().stream()
            .filter(module -> !order.kitchenMirror() || Set.of(PrintModuleCode.GRAB, PrintModuleCode.HOT_KITCHEN).contains(module))
            .sorted()
            .map(moduleCode -> buildOrderPrintOption(
                order.id,
                order.store_id,
                moduleCode,
                evaluation,
                storeEnabled,
                printingMode
            ))
            .toList();
    }

    private OrderPrintOptionResponse buildOrderPrintOption(
        Long orderId,
        Long storeId,
        String moduleCode,
        StoreModuleAccessEvaluation evaluation,
        boolean storeEnabled,
        String printingMode
    ) {
        OrderPrintOptionResponse response = new OrderPrintOptionResponse();
        response.module_code = moduleCode;
        response.label = "Reprint " + moduleCode;
        response.available = false;
        if (!printingModuleDispatchAllowed(evaluation, storeId, moduleCode)) {
            response.unavailable_reason = "Printing feature is disabled";
            return response;
        }
        if (!storeEnabled) {
            response.unavailable_reason = "Store printing mode is disabled";
            return response;
        }
        requireKitchenModule(orderId, moduleCode);
        if (!printingRoleRequirementService.requirement(storeId, moduleCode).required()) {
            response.unavailable_reason = "Printing role is disabled for this Store";
            return response;
        }
        if (PrintModuleCode.HOT_KITCHEN.equals(moduleCode) && !hasPrintableContent(moduleCode, storeId, orderId)) {
            response.unavailable_reason = "Order has no hot kitchen items to print";
            return response;
        }
        if (PrintingMode.MOCK.equals(printingMode)) {
            response.available = true;
            response.unavailable_reason = null;
            return response;
        }
        PrinterAssignment assignment = printerAssignmentRepository.findByStoreIdAndModuleCode(storeId, moduleCode).orElse(null);
        if (assignment == null || assignment.printer_id == null) {
            response.unavailable_reason = "No printer assigned";
            return response;
        }
        if (!Boolean.TRUE.equals(assignment.enabled)) {
            response.unavailable_reason = "Assignment is disabled";
            return response;
        }
        PrinterConfig printer = printerConfigRepository.findById(assignment.printer_id).orElse(null);
        if (printer == null || !Boolean.TRUE.equals(printer.enabled)) {
            response.unavailable_reason = "Assigned printer is unavailable";
            return response;
        }
        response.available = true;
        response.unavailable_reason = null;
        return response;
    }

    private void requirePrintingModule(Long storeId) {
        moduleAccessEvaluator.requireCapability(storeId, ModuleKeys.PRINTING);
    }

    @Override
    public PrinterConnectionTestResponse testConnection(PrinterConnectionTestRequest request) {
        requirePrintingModule(request.store_id);
        PrinterConfig printer = requirePrinterForStore(request.printer_id, request.store_id);
        PrinterConnectionTestResponse response = new PrinterConnectionTestResponse();
        response.checked_at = LocalDateTime.now();
        String printingMode = printerConfigService.getStorePrintingMode(request.store_id);
        if (PrintingMode.DISABLED.equals(printingMode)) {
            response.success = false;
            response.message = "Store printing is disabled.";
            return response;
        }
        if (PrintingMode.MOCK.equals(printingMode)) {
            printer.last_connection_success_at = response.checked_at;
            printer.last_connection_error = "Mock connection test - no physical printer used";
            printer.updated_at = response.checked_at;
            printerConfigRepository.save(printer);
            response.success = true;
            response.message = "Mock connection successful - no physical printer used";
            logger.info("Mock printer connection test succeeded for printer {} store {}", printer.id, printer.store_id);
            return response;
        }
        if (PrintingMode.PAD_DIRECT.equals(printingMode)) {
            response.success = false;
            response.message = "Pad Direct mode requires running connection tests from the Android Pad on the store LAN.";
            logger.info("Skipped backend printer connection test for printer {} store {} because mode is PAD_DIRECT", printer.id, printer.store_id);
            return response;
        }
        Optional<String> cloudBlockMessage = cloudPrintingGuard.blockedBackendTcpMessage(printer);
        if (cloudBlockMessage.isPresent()) {
            printer.last_connection_failed_at = response.checked_at;
            printer.last_connection_error = cloudBlockMessage.get();
            printer.updated_at = response.checked_at;
            printerConfigRepository.save(printer);
            response.success = false;
            response.message = cloudBlockMessage.get();
            logger.warn("Blocked cloud printer connection test for printer {} store {}", printer.id, printer.store_id);
            return response;
        }
        try (Socket socket = new Socket()) {
            int timeout = printer.timeout_ms == null ? 3000 : printer.timeout_ms;
            socket.connect(new InetSocketAddress(printer.ip_address, printer.port == null ? 9100 : printer.port), timeout);
            printer.last_connection_success_at = response.checked_at;
            printer.last_connection_error = null;
            printer.updated_at = response.checked_at;
            printerConfigRepository.save(printer);
            response.success = true;
            response.message = "Connection successful";
            logger.info("Printer connection test succeeded for printer {} store {}", printer.id, printer.store_id);
            return response;
        } catch (Exception exception) {
            printer.last_connection_failed_at = response.checked_at;
            printer.last_connection_error = exception.getMessage();
            printer.updated_at = response.checked_at;
            printerConfigRepository.save(printer);
            response.success = false;
            response.message = exception.getMessage();
            logger.warn("Printer connection test failed for printer {} store {}: {}", printer.id, printer.store_id, exception.getMessage());
            return response;
        }
    }

    private PrintRenderRequest buildRenderRequest(String moduleCode, Long storeId, Long orderId) {
        return buildRenderRequest(moduleCode, storeId, orderId, null, printingDisplayRuleService.activeContext(storeId));
    }

    private PrintRenderRequest buildRenderRequest(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId
    ) {
        return buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, printingDisplayRuleService.activeContext(storeId));
    }

    private PrintRenderRequest buildRenderRequest(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId,
        PrintingDisplayRuleContext ruleContext
    ) {
        Store store = storeRepository.findById(storeId).orElse(null);
        Order order = orderRepository.findById(orderId).orElse(null);
        if (store == null || order == null) {
            return null;
        }
        List<OrderItem> orderItems = orderItemRepository.findAllByOrderId(order.id);
        List<OrderItemOption> orderItemOptions = orderItems.isEmpty() ? List.of() : orderItemOptionRepository.findAllByOrderItemIds(
            orderItems.stream().map(item -> item.id).toList()
        );
        List<KitchenTask> kitchenTasks = kitchenTaskRepository.findAllByOrderId(order.id);
        boolean updateTicket = orderUpdateBatchId != null && supportsAutomaticUpdateTicket(moduleCode);
        if (updateTicket) {
            Set<Long> modifiedOrderItemIds = orderItems.stream()
                .filter(item -> orderUpdateBatchId.equals(item.order_update_batch_id))
                .map(item -> item.id)
                .collect(java.util.stream.Collectors.toSet());
            orderItems = orderItems.stream()
                .filter(item -> modifiedOrderItemIds.contains(item.id))
                .toList();
            orderItemOptions = orderItemOptions.stream()
                .filter(option -> modifiedOrderItemIds.contains(option.order_item_id))
                .toList();
            kitchenTasks = kitchenTasks.stream()
                .filter(task -> modifiedOrderItemIds.contains(task.order_item_id))
                .toList();
        }
        PrintRenderRequest request = new PrintRenderRequest();
        request.allo_current = alloPrintingPolicy.allowsPadDirect(store);
        request.module_code = moduleCode;
        request.store = store;
        diningTableDisplayService.apply(order);
        request.order = order;
        request.order_items = orderItems;
        request.order_item_options = orderItemOptions;
        request.kitchen_tasks = kitchenTasks;
        request.happened_at = LocalDateTime.now();
        request.is_update_ticket = updateTicket;
        request.order_update_batch_id = orderUpdateBatchId;
        request.printing_rules = ruleContext;
        boolean currentReprint = request.allo_current && com.restaurant.system.printing.service.ManualReprintService.currentIntent() != null;
        if (currentReprint) {
            if (PrintModuleCode.FRONTDESK_RECEIPT.equals(moduleCode) && "completed".equals(order.status)) {
                var payment = alloCheckoutLedger.payment(order.id);
                if (payment != null && "CASH".equals(payment.get("method")) && payment.get("cash_rounding") != null) {
                    request.allo_cash_rounding = (java.math.BigDecimal)payment.get("cash_rounding");
                    request.allo_cash_received = (java.math.BigDecimal)payment.get("received");
                }
            }
            request.order_items = com.restaurant.system.allo.AlloMoney.effectiveItems(orderItems, orderItemOptions);
            request.order_item_options = com.restaurant.system.allo.AlloMoney.effectiveOptions(orderItems, orderItemOptions);
            var quantities = request.order_items.stream().collect(java.util.stream.Collectors.toMap(i->i.id,i->i.quantity));
            var originalItems = orderItems;
            request.kitchen_tasks = kitchenTasks.stream().filter(t->quantities.containsKey(t.order_item_id)).map(t->{
                var copy=new KitchenTask();com.restaurant.system.allo.AlloCopies.copy(t,copy);
                var original=originalItems.stream().filter(i->i.id.equals(t.order_item_id)).findFirst().orElseThrow();
                copy.quantity=(t.quantity==null?1:t.quantity)*quantities.get(t.order_item_id)/original.quantity;return copy;
            }).toList();
            request.receipt_context = receiptContexts == null ? null : receiptContexts.freeze(store,moduleCode,orderId,null);
        } else if (receiptContexts != null) {
            request.receipt_context = receiptContexts.forEvent(store, moduleCode, orderId, orderUpdateBatchId);
        }
        if (request.receipt_context != null) {
            Set<Long> frozenIds = new java.util.HashSet<>(request.receipt_context.order_item_ids);
            request.order_items = request.order_items.stream().filter(i -> frozenIds.contains(i.id)).toList();
            request.order_item_options = request.order_item_options.stream().filter(i -> frozenIds.contains(i.order_item_id)).toList();
            request.kitchen_tasks = request.kitchen_tasks.stream().filter(i -> frozenIds.contains(i.order_item_id)).toList();
        }
        return request;
    }

    private String renderOrderContent(String moduleCode, Long storeId, Long orderId) {
        return renderOrderContent(moduleCode, storeId, orderId, null, printingDisplayRuleService.activeContext(storeId));
    }

    private String renderOrderContent(String moduleCode, Long storeId, Long orderId, Long orderUpdateBatchId) {
        return renderOrderContent(moduleCode, storeId, orderId, orderUpdateBatchId, printingDisplayRuleService.activeContext(storeId));
    }

    private String renderOrderContent(
        String moduleCode,
        Long storeId,
        Long orderId,
        Long orderUpdateBatchId,
        PrintingDisplayRuleContext ruleContext
    ) {
        PrintRenderRequest renderRequest = buildRenderRequest(moduleCode, storeId, orderId, orderUpdateBatchId, ruleContext);
        if (renderRequest == null) {
            throw new BusinessException("No render data was available");
        }
        ReceiptRenderer renderer = orderRenderer(moduleCode, renderRequest);
        if (renderer == null) {
            throw new BusinessException("No renderer is registered for module " + moduleCode);
        }
        String content = renderer.render(renderRequest);
        if (content == null || content.isBlank()) {
            throw new BusinessException("Rendered content was blank");
        }
        return content;
    }

    private int resolveCopyCount(String moduleCode, PrinterAssignment assignment, Order order) {
        if (!PrintModuleCode.FRONTDESK_RECEIPT.equals(moduleCode) || order == null || !isTakeout(order)) {
            return 1;
        }
        Integer configuredCopies = assignment == null ? null : assignment.takeout_receipt_copies;
        return configuredCopies != null && configuredCopies >= 2 ? 2 : 1;
    }

    private boolean isTakeout(Order order) {
        return "pickup".equalsIgnoreCase(order.order_type) || "takeout".equalsIgnoreCase(order.order_type);
    }

    private boolean supportsAutomaticUpdateTicket(String moduleCode) {
        return PrintModuleCode.GRAB.equals(moduleCode)
            || PrintModuleCode.FRONTDESK_RECEIPT.equals(moduleCode)
            || PrintModuleCode.HOT_KITCHEN.equals(moduleCode);
    }

    private PrinterConfig requirePrinterForJob(PrintJob job) {
        if (job.printer_id != null) {
            return requirePrinterForStore(job.printer_id, job.store_id);
        }
        PrinterAssignment assignment = printerAssignmentRepository.findByStoreIdAndModuleCode(job.store_id, job.module_code)
            .orElseThrow(() -> new BusinessException("No printer assignment exists for module " + job.module_code));
        return requireAssignedPrinter(job.store_id, job.module_code, assignment);
    }

    private PrinterConfig requireAssignedPrinter(Long storeId, String moduleCode, PrinterAssignment assignment) {
        if (assignment == null) {
            throw new BusinessException("No printer assignment exists for module " + moduleCode);
        }
        if (!Boolean.TRUE.equals(assignment.enabled) || assignment.printer_id == null) {
            throw new BusinessException("Printer assignment is disabled or missing printer for module " + moduleCode);
        }
        return requirePrinterForStore(assignment.printer_id, storeId);
    }

    private PrinterConfig requirePrinterForStore(Long printerId, Long storeId) {
        PrinterConfig printer = printerConfigRepository.findById(printerId)
            .orElseThrow(() -> new BusinessException("Printer not found"));
        if (!storeId.equals(printer.store_id)) {
            throw new BusinessException("Printer does not belong to store");
        }
        return printer;
    }

    private boolean deferManualRealTransport(PrintJob job, PrinterConfig printer, String content, String fontSize) {
        return com.restaurant.system.printing.service.ManualReprintService.deferRealTransport(() -> {
            try {
                sendToPrinter(printer, content, fontSize);
                printJobService.markPrinted(job, printer);
            } catch (Exception exception) {
                printJobService.markFailed(job, printer, "REPRINT_FAILED", exception.getMessage());
            }
        });
    }

    private String normalizeReceiptType(String receiptType) {
        if (PrintModuleCode.FRONTDESK_RECEIPT.equals(receiptType)) {
            return PrintModuleCode.FRONTDESK_RECEIPT;
        }
        if (PrintModuleCode.GRAB.equals(receiptType)) {
            return PrintModuleCode.GRAB;
        }
        if (PrintModuleCode.HOT_KITCHEN.equals(receiptType)) {
            return PrintModuleCode.HOT_KITCHEN;
        }
        throw new BusinessException("receiptType must be GRAB, FRONTDESK_RECEIPT, or HOT_KITCHEN");
    }

    private String buildDiagnosticSnapshot(String moduleCode, Store store, String mode, String source) {
        String snapshot = buildPayloadSnapshot(moduleCode, store.id, null, source);
        return alloPrintingPolicy.allowsPadDirect(store)
            ? com.restaurant.system.delivery.ReceiptArtifact.withDiagnosticIntent(snapshot, mode) : snapshot;
    }

    private String buildPayloadSnapshot(String moduleCode, Long storeId, Long orderId, String source) {
        String payload = "{\"source\":\"" + source + "\",\"module_code\":\"" + moduleCode + "\",\"store_id\":" + storeId + ",\"order_id\":" + orderId + "}";
        if ("ORDER_CENTER_REPRINT".equals(source) && receiptContexts!=null && alloPrintingPolicy.allowsPadDirect(storeId))
            return receiptContexts.withContext(payload,receiptContexts.freeze(storeRepository.findById(storeId).orElseThrow(),moduleCode,orderId,null));
        return payload;
    }

    private boolean markCloudPrivatePrinterBlocked(PrintJob job, PrinterConfig printer) {
        Optional<String> blockedMessage = cloudPrintingGuard.blockedBackendTcpMessage(printer);
        if (blockedMessage.isEmpty()) {
            return false;
        }
        printJobService.markFailed(job, printer, CloudPrintingGuard.ERROR_CODE, blockedMessage.get());
        return true;
    }

    private void logMockPrint(String moduleCode, PrinterConfig printer, PrintJob job, String content) {
        logger.info(
            "\n===== MOCK PRINT START =====\nModule: {}\nPrinter: {}\nPrint Job ID: {}\nOrder ID: {}\n\n{}\n===== MOCK PRINT END =====",
            moduleCode,
            printer == null || printer.name == null ? "Mock Printer" : printer.name,
            job == null ? "N/A" : job.id,
            job == null ? "N/A" : job.order_id,
            content == null ? "" : content
        );
    }

    private boolean printingModuleDispatchAllowed(
        StoreModuleAccessEvaluation evaluation,
        Long storeId,
        String moduleCode
    ) {
        if (evaluation.allowed()) {
            return true;
        }
        if (!StoreModuleAccessEvaluator.MODULE_HARDWARE_CAPABILITY_MISSING.equals(evaluation.errorCode())) {
            return false;
        }
        String capabilityKey = switch (moduleCode) {
            case PrintModuleCode.GRAB -> HardwareCapabilityKeys.PRINT_GRAB;
            case PrintModuleCode.FRONTDESK_RECEIPT -> HardwareCapabilityKeys.PRINT_FRONTDESK_RECEIPT;
            case PrintModuleCode.HOT_KITCHEN -> HardwareCapabilityKeys.PRINT_HOT_KITCHEN;
            default -> null;
        };
        if (capabilityKey == null) {
            return false;
        }
        return moduleCapabilityProvider.hardwareReadiness(storeId).stream()
            .filter(readiness -> capabilityKey.equals(readiness.capabilityKey()))
            .findFirst()
            .map(StoreHardwareCapabilityReadiness::dependencySatisfied)
            .orElse(false);
    }

    private void sendToPrinter(PrinterConfig printer, String content) {
        sendToPrinter(printer, content, printer.text_encoding, printer.escpos_code_page);
    }

    private void sendToPrinter(PrinterConfig printer, String content, String overrideEncoding, Integer overrideCodePage) {
        sendToPrinter(printer, content, overrideEncoding, overrideCodePage, printer.font_size);
    }

    private void sendToPrinter(PrinterConfig printer, String content, String overrideFontSize) {
        sendToPrinter(printer, content, printer.text_encoding, printer.escpos_code_page, overrideFontSize);
    }

    private void sendToPrinter(
        PrinterConfig printer,
        String content,
        String overrideEncoding,
        Integer overrideCodePage,
        String overrideFontSize
    ) {
        PrinterTransport transport = printerTransports.stream()
            .filter(candidate -> candidate.supports(printer.printer_type))
            .findFirst()
            .orElseThrow(() -> new BusinessException("No printer transport available for type " + printer.printer_type));
        transport.print(printer, content, overrideEncoding, overrideCodePage, overrideFontSize);
    }

    private void sendDiagnosticGrabTicket(PrinterConfig printer, EscPosFontTestMode mode) {
        PrinterTransport transport = printerTransports.stream()
            .filter(candidate -> candidate.supports(printer.printer_type))
            .findFirst()
            .orElseThrow(() -> new BusinessException("No printer transport available for type " + printer.printer_type));

        transport.printDiagnosticTicket(
            printer,
            List.of(
                "",
                mode.label,
                "GRAB TICKET",
                "--------------------------------",
                "Table/Pickup: T2",
                "Order Type: Dine-in",
                "",
                "Sample Content",
                "--------------------------------"
            ),
            List.of(
                "黄瓜 x1",
                "炸春卷 x1",
                "炸馒头 x1",
                "",
                "大二(S) | 走香 走牛 +蛋 +葱",
                "中素",
                "中酸大宽"
            ),
            List.of(
                "--------------------------------",
                "No order number printed.",
                ""
            ),
            printer.text_encoding,
            printer.escpos_code_page,
            mode
        );
    }

    private String buildTestPrintContent(Store store, PrinterConfig printer, String moduleCode, boolean padDiagnostic) {
        // Diagnostic identity remains readable on GBK devices even when a display name
        // contains unsupported accents. Real receipts retain strict, unchanged encoding.
        String storeLabel = store.name == null ? "Store" : store.name;
        String printerLabel = printer.name == null ? "Printer #" + printer.id : printer.name;
        if (padDiagnostic) {
            var charset = com.restaurant.system.delivery.ReceiptArtifact.physicalCharset(printer);
            if (!charset.newEncoder().canEncode(storeLabel)) storeLabel = store.code + " (#" + store.id + ")";
            if (!charset.newEncoder().canEncode(printerLabel)) printerLabel = "Printer #" + printer.id;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("\n");
        builder.append("PRINT CENTER TEST\n");
        builder.append("--------------------------------\n");
        builder.append("Store: ").append(storeLabel).append("\n");
        builder.append("Printer: ").append(printerLabel).append("\n");
        if (moduleCode != null && !moduleCode.isBlank()) {
            builder.append("Module: ").append(moduleCode).append("\n");
        }
        builder.append("Time: ").append(LocalDateTime.now().format(TIME_FORMATTER)).append("\n");
        builder.append("Status: Test print successful\n\n");
        return builder.toString();
    }

    private String buildCurrentFontSizeTestContent(Store store, PrinterConfig printer) {
        StringBuilder builder = new StringBuilder();
        builder.append("\n");
        builder.append("CURRENT FONT SIZE TEST\n");
        builder.append("--------------------------------\n");
        builder.append("Store: ").append(store.name == null ? "Store" : store.name).append("\n");
        builder.append("Printer: ").append(printer.name).append("\n");
        builder.append("Font Size: ").append(printer.font_size == null || printer.font_size.isBlank() ? "MEDIUM" : printer.font_size).append("\n");
        builder.append("Time: ").append(LocalDateTime.now().format(TIME_FORMATTER)).append("\n");
        builder.append("--------------------------------\n");
        builder.append(PrintMarkup.doubleHeight("黄瓜 x1")).append("\n");
        builder.append(PrintMarkup.doubleHeight("炸春卷 x1")).append("\n");
        builder.append(PrintMarkup.doubleHeight("大二(S) | 走香 走牛 +蛋 +葱")).append("\n");
        builder.append("--------------------------------\n\n");
        return builder.toString();
    }

    private String buildGrabModuleTestContent(Store store, String effectiveFontSize) {
        StringBuilder builder = new StringBuilder();
        builder.append("\n");
        builder.append("GRAB TICKET\n");
        builder.append("--------------------------------\n");
        builder.append("Store: ").append(store.name == null ? "Store" : store.name).append("\n");
        builder.append("Table/Pickup: T2\n");
        builder.append("Order Type: Dine-in\n");
        builder.append("Font Size: ").append(effectiveFontSize).append("\n");
        builder.append("Submitted: ").append(LocalDateTime.now().format(TIME_FORMATTER)).append("\n");
        builder.append("--------------------------------\n");
        builder.append(PrintMarkup.doubleHeight("黄瓜 x1")).append("\n");
        builder.append(PrintMarkup.doubleHeight("炸春卷 x1")).append("\n");
        builder.append(PrintMarkup.doubleHeight("大二(S) | 走香 走牛 +蛋 +葱")).append("\n");
        builder.append(PrintMarkup.doubleHeight("备注：只要一根面")).append("\n");
        builder.append("--------------------------------\n\n");
        return builder.toString();
    }

    private String buildAssignedModuleTestContent(Long storeId, String moduleCode, String effectiveFontSize) {
        Store store = storeRepository.findById(storeId).orElseThrow(() -> new BusinessException("Store not found"));
        if (PrintModuleCode.FRONTDESK_RECEIPT.equals(moduleCode)) {
            ReceiptRenderer renderer = renderersByModuleCode.get(PrintModuleCode.FRONTDESK_RECEIPT);
            if (renderer == null) {
                throw new BusinessException("No renderer is registered for module " + moduleCode);
            }
            return renderer.render(buildFrontdeskReceiptTestRequest(store));
        }
        if (PrintModuleCode.GRAB.equals(moduleCode)) {
            ReceiptRenderer renderer = renderersByModuleCode.get(PrintModuleCode.GRAB);
            if (renderer == null) {
                throw new BusinessException("No renderer is registered for module " + moduleCode);
            }
            return renderer.render(buildGrabReceiptTestRequest(store));
        }
        if (PrintModuleCode.HOT_KITCHEN.equals(moduleCode)) {
            ReceiptRenderer renderer = renderersByModuleCode.get(PrintModuleCode.HOT_KITCHEN);
            if (renderer == null) {
                throw new BusinessException("No renderer is registered for module " + moduleCode);
            }
            return renderer.render(buildHotKitchenReceiptTestRequest(store));
        }
        throw new BusinessException("Module test printing is not supported for " + moduleCode + " yet.");
    }

    private String resolveEffectiveFontSize(PrinterAssignment assignment, PrinterConfig printer) {
        if (assignment != null && assignment.font_size != null && !assignment.font_size.isBlank()) {
            return assignment.font_size;
        }
        if (printer.font_size != null && !printer.font_size.isBlank()) {
            return printer.font_size;
        }
        return "MEDIUM";
    }

    private PrintRenderRequest buildFrontdeskReceiptTestRequest(Store store) {
        Order order = new Order();
        order.id = -1L;
        order.store_id = store.id;
        order.order_type = "dine_in";
        order.table_no = "T2";
        order.pickup_no = null;
        order.subtotal_amount = new java.math.BigDecimal("26.99");
        order.total_amount = TaxCalculator.calculateTotal(order.subtotal_amount);
        order.submitted_at = LocalDateTime.now();

        OrderItem mainItem = new OrderItem();
        mainItem.id = -101L;
        mainItem.order_id = order.id;
        mainItem.item_name_snapshot_zh = "传统牛肉面";
        mainItem.item_name_snapshot_en = "Traditional Beef Noodle";
        mainItem.quantity = 1;
        mainItem.unit_price = new java.math.BigDecimal("21.00");
        mainItem.line_amount = new java.math.BigDecimal("21.00");
        mainItem.combo_role = "main";
        mainItem.status = "submitted";

        OrderItem friedItem = new OrderItem();
        friedItem.id = -102L;
        friedItem.order_id = order.id;
        friedItem.item_name_snapshot_zh = "炸春卷";
        friedItem.item_name_snapshot_en = "Spring Roll";
        friedItem.quantity = 1;
        friedItem.unit_price = new java.math.BigDecimal("5.99");
        friedItem.line_amount = new java.math.BigDecimal("5.99");
        friedItem.combo_role = "standalone";
        friedItem.status = "submitted";

        OrderItemOption sizeOption = new OrderItemOption();
        sizeOption.order_item_id = mainItem.id;
        sizeOption.option_type_snapshot = "size";
        sizeOption.option_name_snapshot_zh = "大碗";
        sizeOption.option_name_snapshot_en = "Large";
        sizeOption.price_delta = java.math.BigDecimal.ZERO;
        sizeOption.quantity = 1;

        OrderItemOption noodleOption = new OrderItemOption();
        noodleOption.order_item_id = mainItem.id;
        noodleOption.option_type_snapshot = "noodle_type";
        noodleOption.option_name_snapshot_zh = "二细";
        noodleOption.option_name_snapshot_en = "Erxi";
        noodleOption.price_delta = java.math.BigDecimal.ZERO;
        noodleOption.quantity = 1;

        OrderItemOption comboOption = new OrderItemOption();
        comboOption.order_item_id = mainItem.id;
        comboOption.option_type_snapshot = "addon";
        comboOption.option_name_snapshot_zh = "套餐";
        comboOption.option_name_snapshot_en = "Combo";
        comboOption.price_delta = new java.math.BigDecimal("5.00");
        comboOption.quantity = 1;

        OrderItemOption paidAddon = new OrderItemOption();
        paidAddon.order_item_id = mainItem.id;
        paidAddon.option_type_snapshot = "addon";
        paidAddon.option_name_snapshot_zh = "加面";
        paidAddon.option_name_snapshot_en = "Extra Noodles";
        paidAddon.price_delta = new java.math.BigDecimal("3.99");
        paidAddon.quantity = 1;

        PrintRenderRequest request = new PrintRenderRequest();
        request.module_code = PrintModuleCode.FRONTDESK_RECEIPT;
        request.store = store;
        request.order = order;
        request.order_items = List.of(mainItem, friedItem);
        request.order_item_options = List.of(sizeOption, noodleOption, comboOption, paidAddon);
        request.kitchen_tasks = List.of();
        request.happened_at = LocalDateTime.now();
        return request;
    }

    private PrintRenderRequest buildGrabReceiptTestRequest(Store store) {
        Order order = new Order();
        order.id = -2L;
        order.store_id = store.id;
        order.order_type = "dine_in";
        order.table_no = "T2";
        order.submitted_at = LocalDateTime.now();

        OrderItem coldItem = new OrderItem();
        coldItem.id = -201L;
        coldItem.order_id = order.id;
        coldItem.item_name_snapshot_zh = "拌黄瓜";
        coldItem.item_name_snapshot_en = "Cucumber Salad";
        coldItem.category_code_snapshot = "SIDE";
        coldItem.quantity = 1;
        coldItem.status = "submitted";

        OrderItem coldItemTwo = new OrderItem();
        coldItemTwo.id = -203L;
        coldItemTwo.order_id = order.id;
        coldItemTwo.item_name_snapshot_zh = "毛豆";
        coldItemTwo.item_name_snapshot_en = "Edamame";
        coldItemTwo.category_code_snapshot = "SIDE";
        coldItemTwo.quantity = 1;
        coldItemTwo.status = "submitted";

        OrderItem noodleItem = new OrderItem();
        noodleItem.id = -202L;
        noodleItem.order_id = order.id;
        noodleItem.item_name_snapshot_zh = "传统牛肉面";
        noodleItem.item_name_snapshot_en = "Traditional Beef Noodle";
        noodleItem.category_code_snapshot = "SOUP_NOODLE";
        noodleItem.quantity = 1;
        noodleItem.status = "submitted";
        noodleItem.notes = "只要一根面";

        KitchenTask coldTask = new KitchenTask();
        coldTask.id = -301L;
        coldTask.order_id = order.id;
        coldTask.order_item_id = coldItem.id;
        coldTask.store_id = store.id;
        coldTask.station_code = "COLD";
        coldTask.item_name_snapshot_zh = "拌黄瓜";
        coldTask.item_name_snapshot_en = "Cucumber Salad";
        coldTask.special_instructions_snapshot = "黄瓜";
        coldTask.status = "pending";
        coldTask.quantity = 1;
        coldTask.created_at = LocalDateTime.now();

        KitchenTask coldTaskTwo = new KitchenTask();
        coldTaskTwo.id = -303L;
        coldTaskTwo.order_id = order.id;
        coldTaskTwo.order_item_id = coldItemTwo.id;
        coldTaskTwo.store_id = store.id;
        coldTaskTwo.station_code = "COLD";
        coldTaskTwo.item_name_snapshot_zh = "毛豆";
        coldTaskTwo.item_name_snapshot_en = "Edamame";
        coldTaskTwo.special_instructions_snapshot = "毛豆";
        coldTaskTwo.status = "pending";
        coldTaskTwo.quantity = 1;
        coldTaskTwo.created_at = LocalDateTime.now().plusNanos(1);

        KitchenTask noodleTask = new KitchenTask();
        noodleTask.id = -302L;
        noodleTask.order_id = order.id;
        noodleTask.order_item_id = noodleItem.id;
        noodleTask.store_id = store.id;
        noodleTask.station_code = "NOODLE";
        noodleTask.item_name_snapshot_zh = "传统牛肉面";
        noodleTask.item_name_snapshot_en = "Traditional Beef Noodle";
        noodleTask.special_instructions_snapshot = "大二(S) | 走牛 +蛋 +葱 +香菜";
        noodleTask.status = "pending";
        noodleTask.quantity = 1;
        noodleTask.created_at = LocalDateTime.now().plusSeconds(1);

        PrintRenderRequest request = new PrintRenderRequest();
        request.module_code = PrintModuleCode.GRAB;
        request.store = store;
        request.order = order;
        request.order_items = List.of(coldItem, coldItemTwo, noodleItem);
        request.order_item_options = List.of();
        request.kitchen_tasks = List.of(coldTask, coldTaskTwo, noodleTask);
        request.happened_at = LocalDateTime.now();
        return request;
    }

    private PrintRenderRequest buildHotKitchenReceiptTestRequest(Store store) {
        Order order = new Order();
        order.id = -3L;
        order.store_id = store.id;
        order.order_type = "dine_in";
        order.table_no = "T2";
        order.submitted_at = LocalDateTime.now();

        OrderItem chowMeinItem = new OrderItem();
        chowMeinItem.id = -401L;
        chowMeinItem.order_id = order.id;
        chowMeinItem.menu_item_id = -501L;
        chowMeinItem.item_name_snapshot_zh = "牛肉炒面";
        chowMeinItem.item_name_snapshot_en = "Beef Chow Mein";
        chowMeinItem.category_code_snapshot = "FRIED_NOODLE";
        chowMeinItem.quantity = 1;
        chowMeinItem.status = "submitted";

        OrderItem noodleWithEggItem = new OrderItem();
        noodleWithEggItem.id = -402L;
        noodleWithEggItem.order_id = order.id;
        noodleWithEggItem.menu_item_id = -502L;
        noodleWithEggItem.item_name_snapshot_zh = "传统牛肉面";
        noodleWithEggItem.item_name_snapshot_en = "Traditional Beef Noodle";
        noodleWithEggItem.category_code_snapshot = "SOUP_NOODLE";
        noodleWithEggItem.quantity = 1;
        noodleWithEggItem.status = "submitted";

        OrderItemOption friedEggOption = new OrderItemOption();
        friedEggOption.order_item_id = noodleWithEggItem.id;
        friedEggOption.option_type_snapshot = "addon";
        friedEggOption.option_code_snapshot = "fried_egg";
        friedEggOption.option_group_snapshot = "ADD_ON";
        friedEggOption.option_name_snapshot_zh = "加煎蛋";
        friedEggOption.option_name_snapshot_en = "Fried Egg";
        friedEggOption.quantity = 1;

        KitchenTask chowMeinTask = new KitchenTask();
        chowMeinTask.id = -601L;
        chowMeinTask.order_id = order.id;
        chowMeinTask.order_item_id = chowMeinItem.id;
        chowMeinTask.store_id = store.id;
        chowMeinTask.station_code = "WOK";
        chowMeinTask.item_name_snapshot_zh = "牛肉炒面";
        chowMeinTask.item_name_snapshot_en = "Beef Chow Mein";
        chowMeinTask.special_instructions_snapshot = "牛炒 | 走洋葱";
        chowMeinTask.status = "pending";
        chowMeinTask.quantity = 1;
        chowMeinTask.created_at = LocalDateTime.now();

        KitchenTask noodleWithEggTask = new KitchenTask();
        noodleWithEggTask.id = -602L;
        noodleWithEggTask.order_id = order.id;
        noodleWithEggTask.order_item_id = noodleWithEggItem.id;
        noodleWithEggTask.store_id = store.id;
        noodleWithEggTask.station_code = "NOODLE";
        noodleWithEggTask.item_name_snapshot_zh = "传统牛肉面";
        noodleWithEggTask.item_name_snapshot_en = "Traditional Beef Noodle";
        noodleWithEggTask.special_instructions_snapshot = "大二(S) | +煎蛋 +葱";
        noodleWithEggTask.status = "pending";
        noodleWithEggTask.quantity = 1;
        noodleWithEggTask.created_at = LocalDateTime.now().plusNanos(1);

        PrintRenderRequest request = new PrintRenderRequest();
        request.module_code = PrintModuleCode.HOT_KITCHEN;
        request.store = store;
        request.order = order;
        request.order_items = List.of(chowMeinItem, noodleWithEggItem);
        request.order_item_options = List.of(friedEggOption);
        request.kitchen_tasks = List.of(chowMeinTask, noodleWithEggTask);
        request.happened_at = LocalDateTime.now();
        return request;
    }

    private String buildEncodingTestContent(Store store, PrinterConfig printer, String encoding, boolean sendCodePage, Integer codePage) {
        StringBuilder builder = new StringBuilder();
        builder.append("\n");
        builder.append("ENCODING TEST\n");
        builder.append("--------------------------------\n");
        builder.append("Store: ").append(store.name == null ? "Store" : store.name).append("\n");
        builder.append("Printer: ").append(printer.name).append("\n");
        builder.append("Encoding: ").append(encoding).append("\n");
        builder.append("ESC/POS Code Page: ")
            .append(sendCodePage ? String.valueOf(codePage) : "none")
            .append("\n");
        builder.append("--------------------------------\n");
        builder.append("Chinese Test\n\n");
        builder.append("牛肉面\n");
        builder.append("炸酱面\n");
        builder.append("凉拌黄瓜\n\n");
        builder.append("English Test\n\n");
        builder.append("## ABC123\n\n");
        builder.append("Time: ").append(LocalDateTime.now().format(TIME_FORMATTER)).append("\n\n");
        return builder.toString();
    }
}
