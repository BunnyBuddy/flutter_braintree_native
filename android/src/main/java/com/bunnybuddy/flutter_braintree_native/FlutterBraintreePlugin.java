package com.bunnybuddy.flutter_braintree_native;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.ActivityResultRegistry;
import androidx.activity.result.ActivityResultRegistryOwner;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.os.BundleCompat;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

import io.flutter.embedding.engine.plugins.FlutterPlugin;
import io.flutter.embedding.engine.plugins.activity.ActivityAware;
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.plugin.common.MethodChannel.MethodCallHandler;
import io.flutter.plugin.common.MethodChannel.Result;

public class FlutterBraintreePlugin
        implements FlutterPlugin, ActivityAware, MethodCallHandler {

    private static final String TAG = "FlutterBraintreePlugin";

    /*
     * These request codes are internal only.
     *
     * They are preserved from the original implementation so that each
     * native payment flow continues to map to exactly the same result
     * handling logic.
     */
    private static final int CUSTOM_ACTIVITY_REQUEST_CODE = 0x420;
    private static final int GOOGLE_PAY_REQUEST_CODE = 0x999;
    private static final int CREDIT_CARD_REQUEST_CODE = 0x888;
    private static final int VENMO_REQUEST_CODE = 0x550;
    private static final int PAYPAL_REQUEST_CODE = 0x777;
    private static final int PAYPAL_RECURRING_REQUEST_CODE = 0x778;

    /*
     * Stable registry key for this plugin's Activity Result launcher.
     *
     * The launcher is unregistered when the plugin detaches from the
     * Activity and registered again when it reattaches.
     */
    private static final String ACTIVITY_RESULT_KEY =
            "flutter_braintree_native.activity_result";

    private Activity activity;

    private MethodChannel channel;

    /*
     * The Flutter Result belonging to the currently running native flow.
     *
     * We intentionally retain this across configuration changes because
     * the Flutter engine/plugin instance can survive Activity recreation.
     */
    private Result activeResult;

    /*
     * Identifies which native Activity is currently running.
     *
     * The Activity Result API no longer gives us an integer requestCode,
     * so we keep the existing request codes ourselves.
     */
    private int activeRequestCode = -1;

    /*
     * Modern Android Activity Result launcher.
     */
    private ActivityResultLauncher<Intent> activityResultLauncher;

    // =========================================================================
    // FlutterPlugin
    // =========================================================================

    @Override
    public void onAttachedToEngine(
            @NonNull FlutterPluginBinding binding
    ) {
        channel = new MethodChannel(
                binding.getBinaryMessenger(),
                "flutter_braintree.custom"
        );

        channel.setMethodCallHandler(this);
    }

    @Override
    public void onDetachedFromEngine(
            @NonNull FlutterPluginBinding binding
    ) {
        if (channel != null) {
            channel.setMethodCallHandler(null);
            channel = null;
        }

        /*
         * The Flutter engine is going away.
         *
         * There is no reason to retain the pending Flutter Result or
         * Activity state beyond the lifetime of this plugin instance.
         */
        activeResult = null;
        activeRequestCode = -1;
    }

    // =========================================================================
    // ActivityAware
    // =========================================================================

    @Override
    public void onAttachedToActivity(
            @NonNull ActivityPluginBinding binding
    ) {
        activity = binding.getActivity();

        registerActivityResultLauncher(activity);
    }

    @Override
    public void onDetachedFromActivityForConfigChanges() {
        /*
         * Do NOT clear activeResult here.
         *
         * The Flutter engine/plugin can survive an Activity configuration
         * change and the pending native payment may still be running.
         */
        unregisterActivityResultLauncher();

        activity = null;
    }

    @Override
    public void onReattachedToActivityForConfigChanges(
            @NonNull ActivityPluginBinding binding
    ) {
        activity = binding.getActivity();

        registerActivityResultLauncher(activity);
    }

    @Override
    public void onDetachedFromActivity() {
        /*
         * This can be a temporary detach as part of Flutter Activity
         * lifecycle handling, so retain activeResult.
         */
        unregisterActivityResultLauncher();

        activity = null;
    }

    // =========================================================================
    // Activity Result API
    // =========================================================================

    private void registerActivityResultLauncher(
            @NonNull Activity hostActivity
    ) {
        /*
         * Flutter's Android Activity is expected to provide the modern
         * ActivityResultRegistry through ActivityResultRegistryOwner.
         *
         * We deliberately check this instead of casting blindly so that
         * an unexpected host Activity fails gracefully.
         */
        if (!(hostActivity instanceof ActivityResultRegistryOwner registryOwner)) {
            Log.e(
                    TAG,
                    "Host Activity does not implement " +
                            "ActivityResultRegistryOwner. " +
                            "Unable to register Activity Result launcher."
            );

            activityResultLauncher = null;
            return;
        }

        ActivityResultRegistry registry = registryOwner.getActivityResultRegistry();

        /*
         * Register directly with the Activity Result Registry because this
         * class is a Flutter plugin, not an Activity or Fragment.
         *
         * This replaces:
         *
         *     activity.startActivityForResult(...)
         *
         * and the old:
         *
         *     ActivityResultListener
         */
        activityResultLauncher = registry.register(
                ACTIVITY_RESULT_KEY,
                new ActivityResultContracts.StartActivityForResult(),
                this::handleActivityResult
        );
    }

    private void unregisterActivityResultLauncher() {
        if (activityResultLauncher != null) {
            activityResultLauncher.unregister();
            activityResultLauncher = null;
        }
    }

    /**
     * Launches one of the plugin's native Activities using the modern
     * Android Activity Result API.
     */
    private void launchActivityForResult(
            @NonNull Intent intent,
            int requestCode
    ) {
        if (activity == null) {
            failActiveResult(
                    "no_activity",
                    "Plugin is not attached to an Activity."
            );
            return;
        }

        if (activityResultLauncher == null) {
            failActiveResult(
                    "activity_result_unavailable",
                    "Activity Result API is not available."
            );
            return;
        }

        /*
         * Preserve the original safety check.
         */
        if (intent.resolveActivity(activity.getPackageManager()) == null) {
            failActiveResult(
                    "activity_not_found",
                    "Unable to launch payment activity."
            );
            return;
        }

        /*
         * Store the request code before launching.
         *
         * ActivityResultContracts.StartActivityForResult does not expose
         * request codes, so this is how we retain the original routing
         * semantics.
         */
        activeRequestCode = requestCode;

        try {
            activityResultLauncher.launch(intent);
        } catch (Exception e) {
            Log.e(
                    TAG,
                    "Unable to launch payment activity.",
                    e
            );

            String message = e.getMessage();

            failActiveResult(
                    "activity_launch_error",
                    message != null
                            ? message
                            : "Unable to launch payment activity."
            );
        }
    }

    /**
     * Central callback for all native payment Activities.
     */
    private void handleActivityResult(
            @NonNull ActivityResult result
    ) {
        /*
         * Protect against stale callbacks.
         */
        if (activeResult == null) {
            activeRequestCode = -1;
            return;
        }

        /*
         * Capture the request code locally before clearing it.
         */
        final int requestCode = activeRequestCode;

        activeRequestCode = -1;

        switch (requestCode) {

            // -----------------------------------------------------------------
            // Device data / custom activity
            // -----------------------------------------------------------------

            case CUSTOM_ACTIVITY_REQUEST_CODE:
                handleCustomActivityResult(result);
                return;

            // -----------------------------------------------------------------
            // PayPal
            // -----------------------------------------------------------------

            case PAYPAL_REQUEST_CODE:
                handlePayPalResult(result);
                return;

            // -----------------------------------------------------------------
            // PayPal recurring
            // -----------------------------------------------------------------

            case PAYPAL_RECURRING_REQUEST_CODE:
                handlePayPalRecurringResult(result);
                return;

            // -----------------------------------------------------------------
            // Google Pay
            // -----------------------------------------------------------------

            case GOOGLE_PAY_REQUEST_CODE:
                handleGooglePayResult(result);
                return;

            // -----------------------------------------------------------------
            // Card / 3DS
            // -----------------------------------------------------------------

            case CREDIT_CARD_REQUEST_CODE:
                handleCreditCardResult(result);
                return;

            // -----------------------------------------------------------------
            // Venmo
            // -----------------------------------------------------------------

            case VENMO_REQUEST_CODE:
                handleVenmoResult(result);
                return;

            // -----------------------------------------------------------------
            // Unknown
            // -----------------------------------------------------------------

            default:
                Log.e(
                        TAG,
                        "Received unknown Activity result request code: "
                                + requestCode
                );

                activeResult.error(
                        "unknown_activity_result",
                        "Unknown activity result request code: "
                                + requestCode,
                        null
                );

                activeResult = null;
                return;
        }
    }

    // =========================================================================
    // Custom Activity / Device Data
    // =========================================================================

    private void handleCustomActivityResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String type = data.getStringExtra("type");

            if ("paymentMethodNonce".equals(type)) {

                /*
                 * The old code used:
                 *
                 *     data.getSerializableExtra("paymentMethodNonce")
                 *
                 * which is deprecated on newer Android versions.
                 *
                 * BundleCompat provides the modern type-safe equivalent.
                 */
                Serializable paymentMethodNonce =
                        getSerializableExtra(
                                data
                        );

                activeResult.success(paymentMethodNonce);

            } else if ("deviceData".equals(type)) {

                activeResult.success(
                        data.getStringExtra("deviceData")
                );

            } else {

                activeResult.error(
                        "error",
                        "Invalid activity result type.",
                        null
                );
            }

        } else if (resultCode == Activity.RESULT_CANCELED) {

            String errorMessage =
                    data != null
                            ? data.getStringExtra("error")
                            : null;

            /*
             * Preserve original behavior:
             *
             * RESULT_CANCELED + no error
             *      -> success(null)
             *
             * RESULT_CANCELED + error
             *      -> canceled error
             */
            if (errorMessage == null || errorMessage.isEmpty()) {

                activeResult.success(null);

            } else {

                activeResult.error(
                        "canceled",
                        errorMessage,
                        null
                );
            }

        } else {

            String errorMessage =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown error";

            activeResult.error(
                    "error",
                    errorMessage,
                    null
            );
        }

        activeResult = null;
    }

    // =========================================================================
    // PayPal
    // =========================================================================

    private void handlePayPalResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String nonce =
                    data.getStringExtra("nonce");

            String email =
                    data.getStringExtra("email");

            String payerId =
                    data.getStringExtra("payerId");

            String deviceData =
                    data.getStringExtra("deviceData");

            Map<String, Object> resultMap =
                    new HashMap<>();

            resultMap.put("nonce", nonce);
            resultMap.put("email", email);
            resultMap.put("payerId", payerId);
            resultMap.put("deviceData", deviceData);
            resultMap.put("email", data.getStringExtra("email"));
            resultMap.put("shippingAddress", readShippingAddress(data));

            activeResult.success(resultMap);

        } else if (resultCode == Activity.RESULT_CANCELED) {

            /*
             * PayPal Activity uses:
             *
             *     setResult(Activity.RESULT_CANCELED);
             *
             * for normal cancellation.
             *
             * Therefore this becomes success(null).
             */
            if (data == null || !data.hasExtra("error")) {

                activeResult.success(null);

            } else {

                activeResult.error(
                        "canceled",
                        data.getStringExtra("error"),
                        null
                );
            }

        } else {

            String error =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown PayPal error";

            activeResult.error(
                    "error",
                    error,
                    null
            );
        }

        activeResult = null;
    }

    // =========================================================================
    // PayPal Recurring
    // =========================================================================

    private void handlePayPalRecurringResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String firstName =
                    data.getStringExtra("firstName");

            String lastName =
                    data.getStringExtra("lastName");

            String nonce =
                    data.getStringExtra("nonce");

            String email =
                    data.getStringExtra("email");

            String payerId =
                    data.getStringExtra("payerId");

            String deviceData =
                    data.getStringExtra("deviceData");

            Map<String, Object> resultMap =
                    new HashMap<>();

            resultMap.put("firstName", firstName);
            resultMap.put("lastName", lastName);
            resultMap.put("nonce", nonce);
            resultMap.put("email", email);
            resultMap.put("payerId", payerId);
            resultMap.put("deviceData", deviceData);

            activeResult.success(resultMap);

        } else if (resultCode == Activity.RESULT_CANCELED) {

            /*
             * PayPalRecurringActivity returns plain RESULT_CANCELED
             * for cancellation.
             */
            if (data == null || !data.hasExtra("error")) {

                activeResult.success(null);

            } else {

                activeResult.error(
                        "canceled",
                        data.getStringExtra("error"),
                        null
                );
            }

        } else {

            String error =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown error";

            activeResult.error(
                    "error",
                    error,
                    null
            );
        }

        activeResult = null;
    }


    private Map<String, Object> readShippingAddress(Intent intent) {
        android.os.Bundle bundle = intent.getBundleExtra("shippingAddress");
        if (bundle == null || bundle.isEmpty()) return null;
        Map<String, Object> address = new HashMap<>();
        for (String key : bundle.keySet()) address.put(key, bundle.getString(key));
        return address;
    }

    // =========================================================================
    // Google Pay
    // =========================================================================

    private void handleGooglePayResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String nonce =
                    data.getStringExtra("nonce");

            String deviceData =
                    data.getStringExtra("deviceData");

            Map<String, Object> resultMap =
                    new HashMap<>();

            resultMap.put("nonce", nonce);
            resultMap.put("deviceData", deviceData);
            resultMap.put("shippingAddress", readShippingAddress(data));

            activeResult.success(resultMap);

        } else if (resultCode == Activity.RESULT_CANCELED) {

            /*
             * GooglePayActivity does:
             *
             *     setResult(RESULT_CANCELED);
             *
             * on a normal user cancellation.
             */
            if (data == null || !data.hasExtra("error")) {

                Log.w(
                        "BT_GOOGLE_PAY",
                        "User cancelled Google Pay flow."
                );

                activeResult.success(null);

            } else {

                activeResult.error(
                        "canceled",
                        data.getStringExtra("error"),
                        null
                );
            }

        } else {

            String error =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown Google Pay error";

            activeResult.error(
                    "error",
                    error,
                    null
            );
        }

        activeResult = null;
    }

    // =========================================================================
    // Card / 3DS
    // =========================================================================

    private void handleCreditCardResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String nonce =
                    data.getStringExtra("nonce");

            String deviceData =
                    data.getStringExtra("deviceData");

            boolean liabilityShifted =
                    data.getBooleanExtra(
                            "liabilityShifted",
                            false
                    );

            boolean liabilityShiftPossible =
                    data.getBooleanExtra(
                            "liabilityShiftPossible",
                            false
                    );

            Map<String, Object> resultMap =
                    new HashMap<>();

            resultMap.put("nonce", nonce);
            resultMap.put("deviceData", deviceData);
            resultMap.put(
                    "liabilityShifted",
                    liabilityShifted
            );
            resultMap.put(
                    "liabilityShiftPossible",
                    liabilityShiftPossible
            );

            activeResult.success(resultMap);

        } else if (resultCode == Activity.RESULT_CANCELED) {

            /*
             * CardPaymentActivity uses RESULT_CANCELED with an empty Intent
             * when the user cancels the 3DS challenge.
             *
             * Preserve the existing Flutter behavior:
             * success(null).
             */
            if (data == null || !data.hasExtra("error")) {

                Log.w(
                        "BT_CARD_3DS",
                        "User cancelled card payment flow."
                );

                activeResult.success(null);

            } else {

                activeResult.error(
                        "canceled",
                        data.getStringExtra("error"),
                        null
                );
            }

        } else {

            String error =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown card error";

            activeResult.error(
                    "error",
                    error,
                    null
            );
        }

        activeResult = null;
    }

    // =========================================================================
    // Venmo
    // =========================================================================

    private void handleVenmoResult(
            @NonNull ActivityResult result
    ) {
        final int resultCode = result.getResultCode();
        final Intent data = result.getData();

        if (resultCode == Activity.RESULT_OK && data != null) {

            String nonce =
                    data.getStringExtra("nonce");

            String username =
                    data.getStringExtra("username");

            String deviceData =
                    data.getStringExtra("deviceData");

            Map<String, Object> resultMap =
                    new HashMap<>();

            resultMap.put("nonce", nonce);
            resultMap.put("username", username);
            resultMap.put("deviceData", deviceData);

            activeResult.success(resultMap);

        } else if (resultCode == Activity.RESULT_CANCELED) {

            /*
             * Keep the original behavior for Venmo:
             *
             * RESULT_CANCELED is treated as a canceled error.
             *
             * Note that your current VenmoActivity normally uses RESULT_ERR
             * (= 2) for cancellation, which falls through to the generic
             * error branch below. We preserve that behavior too.
             */
            activeResult.error(
                    "canceled",
                    "User cancelled Venmo",
                    null
            );

        } else {

            /*
             * This also preserves your current VenmoActivity behavior for:
             *
             *     RESULT_ERR = 2
             *
             * where the Activity places the error message in "error".
             */
            String error =
                    data != null
                            ? data.getStringExtra("error")
                            : "Unknown Venmo error";

            activeResult.error(
                    "error",
                    error,
                    null
            );
        }

        activeResult = null;
    }

    // =========================================================================
    // MethodChannel
    // =========================================================================

    @Override
    public void onMethodCall(
            @NonNull MethodCall call,
            @NonNull Result result
    ) {

        /*
         * Only one native payment/activity flow can be active at a time.
         *
         * Preserve the original behavior exactly.
         */
        if (activeResult != null) {

            result.error(
                    "already_running",
                    "Cannot launch another custom activity while one is already running.",
                    null
            );

            return;
        }

        /*
         * Plugin must currently be attached to an Activity.
         */
        if (activity == null) {

            result.error(
                    "no_activity",
                    "Plugin is not attached to an Activity.",
                    null
            );

            return;
        }

        activeResult = result;

        switch (call.method) {

            // =================================================================
            // Card Payment
            // =================================================================

            case "startCardPayment": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified (no clientToken or tokenizationKey)",
                            null
                    );

                    activeResult = null;
                    return;
                }

                Map<String, Object> request =
                        call.argument("request");

                if (request == null) {

                    activeResult.error(
                            "invalid_args",
                            "request is null",
                            null
                    );

                    activeResult = null;
                    return;
                }

                Boolean require3DS =
                        call.argument("require3DS");

                boolean force3DS =
                        require3DS != null && require3DS;

                Boolean forceChallenge =
                        call.argument("forceChallenge");

                boolean challenge =
                        forceChallenge != null && forceChallenge;

                Intent intent =
                        new Intent(
                                activity,
                                CardPaymentActivity.class
                        );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                intent.putExtra(
                        "require3DS",
                        force3DS
                );

                intent.putExtra(
                        "forceChallenge",
                        challenge
                );

                intent.putExtra(
                        "cardNumber",
                        (String) request.get("cardNumber")
                );

                intent.putExtra(
                        "expirationMonth",
                        (String) request.get("expirationMonth")
                );

                intent.putExtra(
                        "expirationYear",
                        (String) request.get("expirationYear")
                );

                intent.putExtra(
                        "cvv",
                        (String) request.get("cvv")
                );

                intent.putExtra(
                        "amount",
                        (String) request.get("amount")
                );

                intent.putExtra(
                        "billingAddress",
                        (String) request.get("billingAddress")
                );

                intent.putExtra(
                        "billingZipCode",
                        (String) request.get("billingZipCode")
                );

                intent.putExtra(
                        "billingCity",
                        (String) request.get("billingCity")
                );

                intent.putExtra(
                        "billingCountryCode",
                        (String) request.get("billingCountryCode")
                );

                intent.putExtra(
                        "billingFirstName",
                        (String) request.get("billingFirstName")
                );

                intent.putExtra(
                        "billingLastName",
                        (String) request.get("billingLastName")
                );

                intent.putExtra(
                        "billingPhoneNumber",
                        (String) request.get("billingPhoneNumber")
                );

                intent.putExtra(
                        "email",
                        (String) request.get("email")
                );

                launchActivityForResult(
                        intent,
                        CREDIT_CARD_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // Device Data
            // =================================================================

            case "collectDeviceData": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified (no clientToken or tokenizationKey)",
                            null
                    );

                    activeResult = null;
                    return;
                }

                Intent intent =
                        new Intent(
                                activity,
                                FlutterBraintreeCustom.class
                        );

                intent.putExtra(
                        "type",
                        "collectDeviceData"
                );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                launchActivityForResult(
                        intent,
                        CUSTOM_ACTIVITY_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // Google Pay
            // =================================================================

            case "startGooglePay": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified (no clientToken or tokenizationKey)",
                            null
                    );

                    activeResult = null;
                    return;
                }

                String amount =
                        call.argument("amount");

                String currencyCode =
                        call.argument("currencyCode");

                String googleMerchantName =
                        call.argument("googleMerchantName");

                String environment =
                        call.argument("environment");

                Intent intent =
                        new Intent(
                                activity,
                                GooglePayActivity.class
                        );

                intent.putExtra(
                        "amount",
                        amount
                );

                intent.putExtra(
                        "currencyCode",
                        currencyCode
                );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                intent.putExtra(
                        "googleMerchantName",
                        googleMerchantName
                );

                intent.putExtra(
                        "environment",
                        environment
                );
                intent.putExtra("requestShippingAddress", Boolean.TRUE.equals(call.argument("requestShippingAddress")));
                intent.putExtra("requestEmail", Boolean.TRUE.equals(call.argument("requestEmail")));
                intent.putExtra("shippingPhoneNumberRequired", Boolean.TRUE.equals(call.argument("shippingPhoneNumberRequired")));
                java.util.ArrayList<String> allowedCountries = call.argument("allowedShippingCountries");
                if (allowedCountries != null) intent.putStringArrayListExtra("allowedShippingCountries", allowedCountries);

                launchActivityForResult(
                        intent,
                        GOOGLE_PAY_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // Venmo
            // =================================================================

            case "startVenmo": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified (no clientToken or tokenizationKey)",
                            null
                    );

                    activeResult = null;
                    return;
                }

                String appLinkUrl =
                        call.argument("appLinkUrl");

                String amount =
                        call.argument("amount");

                String usage =
                        call.argument("usage");

                Intent intent =
                        new Intent(
                                activity,
                                VenmoActivity.class
                        );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                intent.putExtra(
                        "amount",
                        amount
                );

                intent.putExtra(
                        "usage",
                        usage
                );

                intent.putExtra(
                        "appLinkUrl",
                        appLinkUrl
                );

                launchActivityForResult(
                        intent,
                        VENMO_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // PayPal
            // =================================================================

            case "startPayPal": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified (no clientToken or tokenizationKey)",
                            null
                    );

                    activeResult = null;
                    return;
                }

                String amount =
                        call.argument("amount");

                String currencyCode =
                        call.argument("currencyCode");

                String returnUrl =
                        call.argument("returnUrl");

                Boolean userLocationConsent =
                        call.argument("hasUserLocationConsent");

                Intent intent =
                        new Intent(
                                activity,
                                PayPalCheckoutActivity.class
                        );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                intent.putExtra(
                        "amount",
                        amount
                );

                intent.putExtra(
                        "currencyCode",
                        currencyCode
                );

                intent.putExtra(
                        "returnUrl",
                        returnUrl
                );

                intent.putExtra(
                        "hasUserLocationConsent",
                        userLocationConsent != null
                                && userLocationConsent
                );
                intent.putExtra("requestShippingAddress", Boolean.TRUE.equals(call.argument("requestShippingAddress")));
                intent.putExtra("shippingAddressEditable", Boolean.TRUE.equals(call.argument("shippingAddressEditable")));

                launchActivityForResult(
                        intent,
                        PAYPAL_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // PayPal Recurring
            // =================================================================

            case "startPayPalRecurring": {

                String resolvedAuth =
                        resolveAuthorization(call);

                if (resolvedAuth == null) {

                    activeResult.error(
                            "braintree_error",
                            "Authorization not specified",
                            null
                    );

                    activeResult = null;
                    return;
                }

                String amount =
                        call.argument("amount");

                String planName =
                        call.argument("planName");

                String returnUrl =
                        call.argument("returnUrl");

                Boolean userLocationConsent =
                        call.argument("hasUserLocationConsent");

                Intent intent =
                        new Intent(
                                activity,
                                PayPalRecurringActivity.class
                        );

                intent.putExtra(
                        "amount",
                        amount
                );

                /*
                 * IMPORTANT:
                 *
                 * PayPalRecurringActivity reads:
                 *
                 *     getStringExtra("planName")
                 *
                 * The old plugin incorrectly sent:
                 *
                 *     "planeName"
                 *
                 * This is corrected here.
                 */
                intent.putExtra(
                        "planName",
                        planName
                );

                intent.putExtra(
                        "authorization",
                        resolvedAuth
                );

                intent.putExtra(
                        "returnUrl",
                        returnUrl
                );

                intent.putExtra(
                        "hasUserLocationConsent",
                        userLocationConsent != null
                                && userLocationConsent
                );

                launchActivityForResult(
                        intent,
                        PAYPAL_RECURRING_REQUEST_CODE
                );

                return;
            }

            // =================================================================
            // Unknown Method
            // =================================================================

            default:

                result.notImplemented();
                activeResult = null;
                return;
        }
    }

    // =========================================================================
    // Authorization
    // =========================================================================

    private String resolveAuthorization(
            @NonNull MethodCall call
    ) {
        String clientToken =
                call.argument("clientToken");

        String tokenizationKey =
                call.argument("tokenizationKey");

        String authorization =
                call.argument("authorization");

        /*
         * Preserve original precedence:
         *
         * clientToken
         *     ↓
         * tokenizationKey
         *     ↓
         * authorization
         */
        if (clientToken != null && !clientToken.isEmpty()) {
            return clientToken;
        }

        if (tokenizationKey != null && !tokenizationKey.isEmpty()) {
            return tokenizationKey;
        }

        if (authorization != null && !authorization.isEmpty()) {
            return authorization;
        }

        return null;
    }

    // =========================================================================
    // Deprecated Serializable API replacement
    // =========================================================================

    private Serializable getSerializableExtra(
            @NonNull Intent intent
    ) {
        Bundle extras = intent.getExtras();

        if (extras == null) {
            return null;
        }

        /*
         * BundleCompat internally selects the appropriate implementation
         * for the Android version.
         *
         * This avoids directly invoking the deprecated:
         *
         *     Intent.getSerializableExtra(String)
         */
        return BundleCompat.getSerializable(
                extras,
                "paymentMethodNonce",
                Serializable.class
        );
    }

    // =========================================================================
    // Error helper
    // =========================================================================

    private void failActiveResult(
            @NonNull String errorCode,
            @NonNull String errorMessage
    ) {
        if (activeResult != null) {
            activeResult.error(
                    errorCode,
                    errorMessage,
                    null
            );

            activeResult = null;
        }

        activeRequestCode = -1;
    }
}