package com.bunnybuddy.flutter_braintree_native;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.braintreepayments.api.datacollector.DataCollector;
import com.braintreepayments.api.datacollector.DataCollectorRequest;
import com.braintreepayments.api.datacollector.DataCollectorResult;
import com.braintreepayments.api.paypal.PayPalAccountNonce;
import com.braintreepayments.api.paypal.PayPalCheckoutRequest;
import com.braintreepayments.api.paypal.PayPalClient;
import com.braintreepayments.api.paypal.PayPalLauncher;
import com.braintreepayments.api.paypal.PayPalPaymentAuthRequest;
import com.braintreepayments.api.paypal.PayPalPaymentAuthResult;
import com.braintreepayments.api.paypal.PayPalPaymentIntent;
import com.braintreepayments.api.paypal.PayPalPaymentUserAction;
import com.braintreepayments.api.paypal.PayPalPendingRequest;
import com.braintreepayments.api.paypal.PayPalResult;

public class PayPalCheckoutActivity extends AppCompatActivity {

    private PayPalLauncher payPalLauncher;
    private PayPalClient payPalClient;
    private DataCollector dataCollector;
    private String amount;
    private String currencyCode;
    private boolean hasUserLocationConsent = false;
    private boolean requestShippingAddress;
    private boolean shippingAddressEditable;
    private PayPalPendingRequest.Started pendingRequest;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        String authorization = intent.getStringExtra("authorization");

        amount = intent.getStringExtra("amount");
        currencyCode = intent.getStringExtra("currencyCode");
        String returnUrl = intent.getStringExtra("returnUrl");
        hasUserLocationConsent = intent.getBooleanExtra("hasUserLocationConsent", false);
        requestShippingAddress = intent.getBooleanExtra("requestShippingAddress", false);
        shippingAddressEditable = intent.getBooleanExtra("shippingAddressEditable", false);

        if (authorization == null || authorization.isEmpty()) {
            finishError("Missing authorization");
            return;
        }
        if (amount == null || amount.isEmpty()) {
            finishError("Missing amount");
            return;
        }
        if (returnUrl == null || returnUrl.isEmpty()) {
            finishError("Missing returnUrl (AppLink domain)");
            return;
        }

        payPalLauncher = new PayPalLauncher(this);
        String fallbackScheme = getPackageName() + ".braintree";

        Log.d("BraintreePayPal", "Fallback Scheme = " + fallbackScheme);

        payPalClient = new PayPalClient(
                this,
                authorization,
                Uri.parse(returnUrl),
                fallbackScheme
        );

        dataCollector = new DataCollector(this, authorization);

        startCheckout();
    }
    private void startCheckout() {
        PayPalCheckoutRequest request = new PayPalCheckoutRequest(amount, true, PayPalPaymentIntent.SALE, PayPalPaymentUserAction.USER_ACTION_DEFAULT);
        request.setCurrencyCode(currencyCode);
        request.setShippingAddressRequired(requestShippingAddress);
        request.setShippingAddressEditable(shippingAddressEditable);

        payPalClient.createPaymentAuthRequest(this, request, paymentAuthRequest -> {
            if (paymentAuthRequest instanceof PayPalPaymentAuthRequest.Failure) {
                Exception e = ((PayPalPaymentAuthRequest.Failure) paymentAuthRequest).getError();
                finishError(e.getMessage());
                return;
            }

            if (paymentAuthRequest instanceof PayPalPaymentAuthRequest.ReadyToLaunch) {
                PayPalPendingRequest pr = payPalLauncher.launch(this, (PayPalPaymentAuthRequest.ReadyToLaunch) paymentAuthRequest);

                if (pr instanceof PayPalPendingRequest.Started) {
                    pendingRequest = (PayPalPendingRequest.Started) pr;
                } else if (pr instanceof PayPalPendingRequest.Failure) {
                    Exception e = ((PayPalPendingRequest.Failure) pr).getError();
                    finishError(e.getMessage());
                }
            }
        });
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        handleReturnToApp(intent); // for singleTop launch modes
    }

    @Override
    protected void onResume() {
        super.onResume();
        handleReturnToApp(getIntent()); // for non-singleTop launch modes
    }

    private void handleReturnToApp(Intent intent) {
        if (pendingRequest != null) {
            PayPalPaymentAuthResult r =
                    payPalLauncher.handleReturnToApp(pendingRequest, intent);
            pendingRequest = null;

            if (r instanceof PayPalPaymentAuthResult.Success) {
                completePayPalFlow((PayPalPaymentAuthResult.Success) r);
                intent.setData(null);

            } else if (r instanceof PayPalPaymentAuthResult.NoResult) {
                finishCanceled();

            } else if (r instanceof PayPalPaymentAuthResult.Failure) {
                Exception e = ((PayPalPaymentAuthResult.Failure) r).getError();
                finishError(e.getMessage());
            }
        }
    }

    private void completePayPalFlow(PayPalPaymentAuthResult.Success success) {

        payPalClient.tokenize(success, result -> {

            if (result instanceof PayPalResult.Success) {
                PayPalAccountNonce nonce = ((PayPalResult.Success) result).getNonce();

                collectDeviceDataAndFinish(
                        nonce.getString(),
                        nonce.getEmail(),
                        nonce.getPayerId(),
                        nonce.getShippingAddress()
                );

            } else if (result instanceof PayPalResult.Cancel) {
                finishCanceled();
            } else if (result instanceof PayPalResult.Failure) {
                Exception e = ((PayPalResult.Failure) result).getError();
                finishError(e.getMessage());
            }
        });
    }

    private void collectDeviceDataAndFinish(
            String nonce, String email, String payerId, Object shippingAddress) {

        DataCollectorRequest req = new DataCollectorRequest(hasUserLocationConsent);
        dataCollector.collectDeviceData(this, req, r -> {
            String deviceData = null;
            if (r instanceof DataCollectorResult.Success) {
                deviceData = ((DataCollectorResult.Success) r).getDeviceData();
            }

            Intent intent = new Intent();
            intent.putExtra("nonce", nonce);
            intent.putExtra("email", email);
            intent.putExtra("payerId", payerId);
            intent.putExtra("deviceData", deviceData);
            putShippingAddress(intent, shippingAddress);
            setResult(Activity.RESULT_OK, intent);
            finish();
        });
    }


    private Object invokeGetter(Object target, String methodName) {
        if (target == null) return null;
        try { return target.getClass().getMethod(methodName).invoke(target); }
        catch (Exception ignored) { return null; }
    }
    private String addressValue(Object address, String getter) {
        Object value = invokeGetter(address, getter);
        return value == null ? null : value.toString();
    }
    private void putShippingAddress(Intent intent, Object source) {
        if (source == null || !requestShippingAddress) return;
        android.os.Bundle address = new android.os.Bundle();
        address.putString("recipientName", addressValue(source, "getRecipientName"));
        address.putString("firstName", addressValue(source, "getFirstName"));
        address.putString("lastName", addressValue(source, "getLastName"));
        address.putString("streetAddress", addressValue(source, "getStreetAddress"));
        address.putString("extendedAddress", addressValue(source, "getExtendedAddress"));
        address.putString("locality", addressValue(source, "getLocality"));
        address.putString("region", addressValue(source, "getRegion"));
        address.putString("postalCode", addressValue(source, "getPostalCode"));
        address.putString("countryCode", addressValue(source, "getCountryCode"));
        address.putString("phoneNumber", addressValue(source, "getPhoneNumber"));
        intent.putExtra("shippingAddress", address);
    }

    private void finishError(String message) {
        Intent i = new Intent();
        i.putExtra("error", message);
        setResult(Activity.RESULT_CANCELED, i);
        finish();
    }

    private void finishCanceled() {
        Log.w("BraintreePayPal", "⚠️ User cancelled PayPal → returning NULL to Flutter");
        setResult(Activity.RESULT_CANCELED); // No extras
        finish();
    }

}