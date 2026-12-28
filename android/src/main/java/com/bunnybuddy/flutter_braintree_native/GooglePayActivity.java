package com.bunnybuddy.flutter_braintree_native;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.appcompat.app.AppCompatActivity;

import com.braintreepayments.api.core.PaymentMethodNonce;
import com.braintreepayments.api.datacollector.DataCollectorRequest;
import com.braintreepayments.api.datacollector.DataCollector;

import com.braintreepayments.api.datacollector.DataCollectorResult;
import com.braintreepayments.api.googlepay.GooglePayClient;
import com.braintreepayments.api.googlepay.GooglePayLauncher;
import com.braintreepayments.api.googlepay.GooglePayPaymentAuthRequest;
import com.braintreepayments.api.googlepay.GooglePayRequest;
import com.braintreepayments.api.googlepay.GooglePayResult;
import com.braintreepayments.api.googlepay.GooglePayTotalPriceStatus;
import com.braintreepayments.api.googlepay.GooglePayShippingAddressParameters;

public class GooglePayActivity extends AppCompatActivity {
    private static final String TAG = "BT_GOOGLE_PAY";
    private GooglePayLauncher googlePayLauncher;
    private GooglePayClient googlePayClient;
    private String amount;
    private String environment;
    private String currencyCode;
    private String authorization;
    private String googleMerchantName;
    private final boolean hasUserLocationConsent = false;
    private boolean requestShippingAddress;
    private boolean shippingPhoneNumberRequired;
    private java.util.ArrayList<String> allowedShippingCountries;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Log.d(TAG, "========== Google Pay Activity Started ==========");

        Intent intent = getIntent();
        amount = intent.getStringExtra("amount");
        currencyCode = intent.getStringExtra("currencyCode");
        authorization = intent.getStringExtra("authorization");
        environment = intent.getStringExtra("environment");
        googleMerchantName = intent.getStringExtra("googleMerchantName"); // optional
        requestShippingAddress = intent.getBooleanExtra("requestShippingAddress", false);
        shippingPhoneNumberRequired = intent.getBooleanExtra("shippingPhoneNumberRequired", false);
        allowedShippingCountries = intent.getStringArrayListExtra("allowedShippingCountries");

        if (authorization == null || authorization.isEmpty()) {
            finishWithError("Missing tokenization key");
            return;
        }

        if (amount == null || amount.isEmpty()) {
            finishWithError("Missing amount");
            return;
        }

        if (currencyCode == null || currencyCode.isEmpty()) {
            finishWithError("Missing currencyCode");
            return;
        }

        googlePayClient = new GooglePayClient(this, authorization);

        Log.d(TAG, "GooglePayClient created");

        // Create the launcher (must be in onCreate)
        googlePayLauncher = new GooglePayLauncher(this, googlePayPaymentAuthResult -> {

            Log.d(TAG, "Google Pay launcher returned.");
            Log.d(TAG, "Starting tokenization...");

            // Tokenize the result -> GooglePayResult callback
            googlePayClient.tokenize(googlePayPaymentAuthResult, googlePayResult -> {


                if (googlePayResult instanceof GooglePayResult.Success) {

                    Log.d(TAG, "Google Pay SUCCESS");

                    PaymentMethodNonce paymentNonce = ((GooglePayResult.Success) googlePayResult).getNonce();
                    String nonce = paymentNonce.getString();
                    Object shippingAddress = invokeGetter(paymentNonce, "getShippingAddress");


                    // Collect device data via the DataCollector API for fraud detection
                    DataCollector dataCollector = new DataCollector(this, authorization);

                    Log.d(TAG, "Collecting device data...");

                    DataCollectorRequest dcRequest = new DataCollectorRequest(hasUserLocationConsent);
                    dataCollector.collectDeviceData(GooglePayActivity.this, dcRequest, dataCollectorResult -> {


                        if (dataCollectorResult instanceof DataCollectorResult.Success) {

                            String deviceData = ((DataCollectorResult.Success) dataCollectorResult).getDeviceData();

                            Log.d(TAG, "Device data collected.");

                            Intent resultIntent = new Intent();
                            resultIntent.putExtra("nonce", nonce);
                            resultIntent.putExtra("deviceData", deviceData);
                            putShippingAddress(resultIntent, shippingAddress);
                            setResult(Activity.RESULT_OK, resultIntent);
                            finish();
                        } else if (dataCollectorResult instanceof DataCollectorResult.Failure) {
                            Exception e = ((DataCollectorResult.Failure) dataCollectorResult).getError();

                            Log.e(TAG, "Device data failed", e);

                            // Still return nonce but deviceData empty (or include error message)
                            Intent resultIntent = new Intent();
                            resultIntent.putExtra("nonce", nonce);
                            resultIntent.putExtra("deviceData", (String) null);
                            putShippingAddress(resultIntent, shippingAddress);
                            resultIntent.putExtra("deviceDataError", e.getMessage());
                            setResult(Activity.RESULT_OK, resultIntent);
                            finish();
                        } else {

                            Log.w(TAG, "Unknown DataCollectorResult");

                            // unexpected branch
                            Intent resultIntent = new Intent();
                            resultIntent.putExtra("nonce", nonce);
                            resultIntent.putExtra("deviceData", (String) null);
                            setResult(Activity.RESULT_OK, resultIntent);
                            finish();
                        }
                    });
                } else if (googlePayResult instanceof GooglePayResult.Cancel) {

                    Log.d(TAG, "User cancelled Google Pay");

                    setResult(RESULT_CANCELED);
                    finish();

                } else if (googlePayResult instanceof GooglePayResult.Failure) {
                    Exception error = ((GooglePayResult.Failure) googlePayResult).getError();

                    Log.e(TAG, "Google Pay tokenization failed", error);

                    Intent resultIntent = new Intent();
                    resultIntent.putExtra("error", error.getMessage());
                    setResult(Activity.RESULT_CANCELED, resultIntent);
                    finish();
                }
            });
        });

        Log.d(TAG, "GooglePayLauncher created");
    }

    @Override
    protected void onStart() {
        super.onStart();

        launchGooglePay();
    }

    private void launchGooglePay() {

        Log.d(TAG, "Creating GooglePayRequest");

        GooglePayRequest request = new GooglePayRequest(currencyCode, amount, GooglePayTotalPriceStatus.TOTAL_PRICE_STATUS_FINAL);
        request.setEnvironment(environment);
        request.setShippingAddressRequired(requestShippingAddress);
        if (requestShippingAddress) {
            request.setShippingAddressParameters(new GooglePayShippingAddressParameters(allowedShippingCountries, shippingPhoneNumberRequired));
        }

        // attach merchant name if you want (optional)
        if (googleMerchantName != null && !googleMerchantName.isEmpty()) {
            request.setGoogleMerchantName(googleMerchantName);
        }


        googlePayClient.createPaymentAuthRequest(request, googlePayPaymentAuthRequest -> {


            if (googlePayPaymentAuthRequest instanceof GooglePayPaymentAuthRequest.ReadyToLaunch) {

                Log.d(TAG, "ReadyToLaunch");

                googlePayLauncher.launch((GooglePayPaymentAuthRequest.ReadyToLaunch) googlePayPaymentAuthRequest);

            } else if (googlePayPaymentAuthRequest instanceof GooglePayPaymentAuthRequest.Failure) {

                Exception e = ((GooglePayPaymentAuthRequest.Failure) googlePayPaymentAuthRequest).getError();

                Log.e(TAG, "createPaymentAuthRequest FAILED", e);

                finishWithError(e.getMessage());

            } else {

                Log.e(TAG, "Unknown GooglePayPaymentAuthRequest type");

                finishWithError("Unknown createPaymentAuthRequest result");

            }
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

    private void finishWithError(String msg) {
        Log.e(TAG, "Finishing with error: " + msg);
        Intent resultIntent = new Intent();
        resultIntent.putExtra("error", msg);
        setResult(Activity.RESULT_CANCELED, resultIntent);
        finish();
    }
}