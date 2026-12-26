import 'package:flutter/services.dart';

/// A Flutter wrapper around the native Braintree SDKs.
///
/// This class exposes static methods to initiate various
/// payment flows including:
/// - Credit Card (with optional 3D Secure)
/// - PayPal
/// - Google Pay
/// - Apple Pay
/// - Venmo
/// - Device data collection
///
/// All methods communicate with the native Android and iOS SDKs
/// via platform channels.
///
/// ⚠️ The returned nonce must be verified and used on your backend
/// to securely create transactions.

class Braintree {
  static const MethodChannel _kChannel = MethodChannel('flutter_braintree.custom');

  const Braintree._();

  static String? _validateRequired(String fieldName, String value) {
    if (value.trim().isEmpty) {
      return '$fieldName must not be empty';
    }
    return null;
  }

  static String? _validate3DS(bool require3DS, bool forceChallenge) {
    if (!require3DS && forceChallenge) {
      return 'forceChallenge cannot be true when require3DS is false';
    }
    return null;
  }

  /// Starts a credit/debit card payment using the native Braintree SDK,
  /// with optional billing and customer information.
  ///
  /// The [authorization] must be either:
  /// - A valid **client token** generated from your backend, or
  /// - A valid **tokenization key** from your Braintree dashboard.
  ///
  /// The card details are securely tokenized by the native Braintree SDK.
  ///
  /// ## Billing Information
  ///
  /// Supplying billing and customer information is optional, but recommended,
  /// especially when using **3D Secure (3DS)**. Providing accurate billing
  /// details may improve issuer authentication, fraud detection, and increase
  /// the likelihood of a frictionless authentication.
  ///
  /// Available billing fields:
  ///
  /// - [billingAddress] → Street address.
  /// - [billingZipCode] → ZIP / Postal code.
  /// - [billingCity] → Billing city.
  /// - [billingCountryCode] → ISO 3166-1 alpha-2 country code
  ///   (e.g. `"US"`, `"GB"`, `"PK"`).
  /// - [billingFirstName] → Cardholder's first name.
  /// - [billingLastName] → Cardholder's last name.
  /// - [billingPhoneNumber] → Cardholder's phone number.
  /// - [email] → Cardholder's email address.
  ///
  /// ### 3D Secure Options
  ///
  /// The payment flow supports optional **3D Secure (3DS)** verification.
  ///
  /// - [require3DS]
  ///   - If `true` (default), the SDK performs a 3D Secure authentication.
  ///   - If `false`, the card is tokenized without performing 3D Secure.
  ///
  /// - [forceChallenge]
  ///   - If `true`, the SDK requests that the issuing bank presents a
  ///     challenge (OTP, banking app approval, biometric verification, etc.).
  ///     This option only has an effect when [require3DS] is `true`.
  ///   - If `false` (default), the issuer may perform a frictionless
  ///     authentication whenever possible.
  ///
  /// ⚠️ Even when `forceChallenge` is `true`, the issuing bank makes the
  /// final decision whether to display a challenge.
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The payment method nonce.
  ///     - `deviceData` → Fraud detection device data (if available).
  ///     - `liabilityShifted` → Whether liability shifted after successful
  ///       3D Secure authentication.
  ///     - `liabilityShiftPossible` → Whether liability shift was possible.
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the payment flow.
  ///
  /// ⚠️ Always send the returned nonce to your backend to create or authorize
  /// a transaction. Never process payments directly from the client.

  /// Since v0.1.6, billing information can be supplied directly using this
  /// method. The separate startCardPaymentWithBilling() method has been
  /// deprecated and will be removed in the next major release.

  static Future<Map<String, dynamic>?> startCardPayment({
    required String authorization,
    required String cardNumber,
    required String expirationMonth,
    required String expirationYear,
    required String cvv,
    required String amount,

    String? billingAddress,
    String? billingZipCode,
    String? billingCity,
    String? billingCountryCode,
    String? billingFirstName,
    String? billingLastName,
    String? billingPhoneNumber,
    String? email,

    bool require3DS = true,
    bool forceChallenge = false,
  }) async {
    final threeDSError = _validate3DS(require3DS, forceChallenge);
    if (threeDSError != null) {
      return {'error': threeDSError};
    }

    final authError = _validateRequired('authorization', authorization);
    if (authError != null) return {'error': authError};

    if (_validateRequired('cardNumber', cardNumber) != null ||
        _validateRequired('expirationMonth', expirationMonth) != null ||
        _validateRequired('expirationYear', expirationYear) != null ||
        _validateRequired('cvv', cvv) != null ||
        _validateRequired('amount', amount) != null) {
      return {'error': 'Card fields must not be empty'};
    }

    try {
      final result = await _kChannel.invokeMethod('startCardPayment', {
        'authorization': authorization,
        'require3DS': require3DS,
        'forceChallenge': forceChallenge,
        'request': {
          'cardNumber': cardNumber,
          'expirationMonth': expirationMonth,
          'expirationYear': expirationYear,
          'cvv': cvv,
          'amount': amount,

          'billingAddress': billingAddress,
          'billingZipCode': billingZipCode,
          'billingCity': billingCity,
          'billingCountryCode': billingCountryCode,
          'billingFirstName': billingFirstName,
          'billingLastName': billingLastName,
          'billingPhoneNumber': billingPhoneNumber,
          'email': email,
        },
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }

    return null;
  }


  /// @deprecated
  /// Use [startCardPayment] instead.
  ///
  /// Billing information is now supported directly by
  /// [startCardPayment]. This method simply forwards all
  /// arguments and will be removed in the next major release.

  @Deprecated(
    'Use startCardPayment() instead. '
        'Billing information is now supported directly by startCardPayment(). '
        'This method will be removed in the next major release.',
  )
  static Future<Map<String, dynamic>?> startCardPaymentWithBilling({
    required String authorization,
    required String cardNumber,
    required String expirationMonth,
    required String expirationYear,
    required String cvv,
    required String amount,

    String? billingAddress,
    String? billingZipCode,
    String? billingCity,
    String? billingCountryCode,
    String? billingFirstName,
    String? billingLastName,
    String? billingPhoneNumber,
    String? email,

    bool require3DS = true,
    bool forceChallenge = false,
  }) {
    return startCardPayment(
      authorization: authorization,
      cardNumber: cardNumber,
      expirationMonth: expirationMonth,
      expirationYear: expirationYear,
      cvv: cvv,
      amount: amount,

      billingAddress: billingAddress,
      billingZipCode: billingZipCode,
      billingCity: billingCity,
      billingCountryCode: billingCountryCode,
      billingFirstName: billingFirstName,
      billingLastName: billingLastName,
      billingPhoneNumber: billingPhoneNumber,
      email: email,

      require3DS: require3DS,
      forceChallenge: forceChallenge,
    );
  }

  /// Collects device data using Braintree's fraud detection tools.
  ///
  /// The [authorization] must be a valid client token or tokenization key.
  ///
  /// Device data is typically sent to your backend when creating
  /// a transaction to improve fraud detection accuracy.
  ///
  /// Returns:
  /// - A `String` containing device data.
  /// - `null` if device data collection fails.
  ///
  /// Note: Device data collection is optional but recommended
  /// for improved fraud protection.

  static Future<String?> collectDeviceData(String authorization) async {
    final authError = _validateRequired('authorization', authorization);
    if (authError != null) return null;

    try {
      final deviceData = await _kChannel.invokeMethod('collectDeviceData', {
        'authorization': authorization,
      });
      return deviceData as String?;
    } on PlatformException {
      return null;
    }
  }

  /// Starts an Apple Pay payment using the native Braintree SDK (iOS only).
  ///
  /// Requires a valid [tokenizationKey].
  ///
  /// Parameters:
  /// - [amount] → Payment amount as a string (e.g., "10.99").
  /// - [displayName] → The label shown in the Apple Pay sheet.
  /// - [companyName] → Your company name.
  /// - [countryCode] → ISO country code (default: "US").
  /// - [currencyCode] → ISO currency code (default: "USD").
  /// - [merchantIdentifier] → Optional Apple Pay merchant identifier.
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The payment method nonce on success.
  /// - An empty map or `null` if the user cancels.
  /// - `null` if a platform exception occurs.
  ///
  /// ⚠️ Apple Pay must be properly configured in your Apple Developer account.

  static Future<Map<String, dynamic>?> startApplePay({
    required String tokenizationKey,
    required String amount,
    required String displayName,
    required String companyName,
    String countryCode = 'US',
    String currencyCode = 'USD',
    String? merchantIdentifier,
    bool requestShippingAddress = false,
  }) async {
    if (_validateRequired('tokenizationKey', tokenizationKey) != null || _validateRequired('amount', amount) != null || _validateRequired('displayName', displayName) != null || _validateRequired('companyName', companyName) != null) {
      return {'error': 'Apple Pay fields must not be empty'};
    }

    try {
      final result = await _kChannel.invokeMethod('tokenizeApplePay', {
        'authorization': tokenizationKey,
        'request': {
          'amount': amount,
          'label': displayName,
          'company': companyName,
          'merchantIdentifier': merchantIdentifier,
          'countryCode': countryCode,
          'currencyCode': currencyCode,
          'requestShippingAddress': requestShippingAddress,
        }
      });

      return Map<String, dynamic>.from(result ?? {});
    } on PlatformException {
      return null;
    }
  }

  /// Starts a Venmo payment using the native Braintree SDK (Android only).
  ///
  /// Requires a valid [tokenizationKey].
  ///
  /// Parameters:
  /// - [amount] → Optional payment amount (e.g., "10.00").
  /// - [usage] → Either "SINGLE_USE" or "MULTI_USE".
  /// - [appLinkUrl] → Your app-link URL or website domain also known as Universal Link.
  ///
  /// Venmo requires a universal link configured in your app.
  ///
  /// Example:
  ///
  /// Braintree.startVenmo(
  ///   tokenizationKey: "...",
  ///   appLinkUrl: "https://yourdomain.com/braintree-payments/venmo",
  ///   amount: "10.00",
  /// );
  ///
  /// The URL must match:
  ///
  /// • Apple Associated Domains entitlement
  /// • AASA file
  /// • Venmo developer dashboard
  /// • Your app bundle ID
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The Venmo payment method nonce.
  ///     - `username` → The Venmo username associated with the account.
  ///     - `deviceData` → Fraud detection device data (if available).
  /// - A map containing `error` if:
  ///     - The user cancels the Venmo flow.
  ///     - A platform error occurs.
  /// - `null` is not returned for Venmo cancellation (cancellation is treated as an error).
  ///
  /// Note: Venmo availability depends on region and user account eligibility.

  static Future<Map<String, dynamic>?> startVenmo({
    required String tokenizationKey,
    required String appLinkUrl,
    String? amount, // "10.00"
    String usage = "SINGLE_USE", // or "MULTI_USE"
  }) async {
    if (_validateRequired('tokenizationKey', tokenizationKey) != null || _validateRequired('appLinkUrl', appLinkUrl) != null) {
      return {'error': 'tokenizationKey and appLinkUrl must not be empty'};
    }

    try {
      final result = await _kChannel.invokeMethod('startVenmo', {
        'tokenizationKey': tokenizationKey,
        'appLinkUrl': appLinkUrl,
        'amount': amount,
        'usage': usage,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }
    return null;
  }

  /// Starts a Google Pay payment using the native Braintree SDK (Android only).
  ///
  /// Requires a valid [tokenizationKey].
  ///
  /// Parameters:
  /// - [amount] → Payment amount as a string (e.g., "19.99").
  /// - [currencyCode] → ISO currency code (e.g., "USD").
  /// - [merchantName] → Your merchant display name.
  /// - [environment] → Either "TEST" or "PRODUCTION".
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The Google Pay payment method nonce.
  ///     - `deviceData` → Fraud detection device data (if available).
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the Google Pay flow.
  ///
  /// ⚠️ Google Pay must be enabled in your AndroidManifest.
  /// ⚠️ Google Pay must be properly configured in your Google Developer Console.

  static Future<Map<String, dynamic>?> startGooglePay({
    required String tokenizationKey,
    required String amount,
    required String currencyCode,
    required String merchantName,
    required String environment, // "TEST" or "PRODUCTION"
    bool requestShippingAddress = false,
    List<String>? allowedShippingCountries,
    bool shippingPhoneNumberRequired = false,
  }) async {
    if (_validateRequired('tokenizationKey', tokenizationKey) != null ||
        _validateRequired('amount', amount) != null ||
        _validateRequired('currencyCode', currencyCode) != null ||
        _validateRequired('merchantName', merchantName) != null ||
        _validateRequired('environment', environment) != null) {
      return {'error': 'Google Pay fields must not be empty'};
    }

    if (shippingPhoneNumberRequired && !requestShippingAddress) {
      return {
        'error':
            'shippingPhoneNumberRequired requires requestShippingAddress to be true',
      };
    }

    final countries = allowedShippingCountries
        ?.map((country) => country.trim().toUpperCase())
        .toList();

    if (countries != null &&
        countries.any((country) => !RegExp(r'^[A-Z]{2}$').hasMatch(country))) {
      return {
        'error':
            'allowedShippingCountries must contain ISO 3166-1 alpha-2 country codes',
      };
    }

    try {
      final result = await _kChannel.invokeMethod('startGooglePay', {
        'tokenizationKey': tokenizationKey,
        'amount': amount,
        'currencyCode': currencyCode,
        'googleMerchantName': merchantName,
        'environment': environment,
        'requestShippingAddress': requestShippingAddress,
        'allowedShippingCountries': countries,
        'shippingPhoneNumberRequired': shippingPhoneNumberRequired,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }

    return null;
  }

  /// Starts a PayPal checkout flow using the native Braintree SDK.
  ///
  /// The [authorization] must be either a client token or tokenization key.
  ///
  /// Parameters:
  /// - [amount] → Payment amount as a string (e.g., "12.34").
  /// - [currencyCode] → ISO currency code (default: "USD").
  /// - [returnUrl] → Must match your application's URL scheme
  ///   (e.g., "com.yourapp.braintree://paypal").
  /// - [hasUserLocationConsent] → Whether the user has consented to location usage.
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The PayPal payment method nonce.
  ///     - `email` → The PayPal account email (if available).
  ///     - `payerId` → The PayPal payer ID.
  ///     - `deviceData` → Fraud detection device data (if collected).
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the PayPal flow.
  ///
  /// ⚠️ The return URL must match your AndroidManifest or iOS URL scheme configuration.
  /// ⚠️ Always verify the nonce on your backend before completing a transaction.

  static Future<Map<String, dynamic>?> startPayPal({
    required String authorization,
    required String amount,
    String currencyCode = "USD", // Default if not provided
    required String returnUrl,
    bool hasUserLocationConsent = false,
    bool requestShippingAddress = false,
    bool shippingAddressEditable = false,
  }) async {
    if (_validateRequired('authorization', authorization) != null || _validateRequired('amount', amount) != null || _validateRequired('returnUrl', returnUrl) != null) {
      return {'error': 'authorization, amount and returnUrl must not be empty'};
    }

    try {
      final result = await _kChannel.invokeMethod('startPayPal', {
        'authorization': authorization,
        'amount': amount,
        'currencyCode': currencyCode,
        'returnUrl': returnUrl,
        'hasUserLocationConsent': hasUserLocationConsent,
        'requestShippingAddress': requestShippingAddress,
        'shippingAddressEditable': shippingAddressEditable,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }
    return null;
  }

  /// Starts a PayPal recurring (subscription) flow using the native Braintree SDK.
  ///
  /// This flow creates a **billing agreement** with the user's PayPal account,
  /// allowing your backend to charge the user in the future without requiring
  /// them to re-authenticate.
  ///
  /// ⚠️ This method does NOT charge the user immediately.
  /// It only returns a payment method nonce that must be sent to your backend
  /// to create a payment method and perform recurring billing.
  ///
  /// Parameters:
  /// - [authorization] → A client token or tokenization key from your backend.
  /// - [amount] → Subscription amount as a string (e.g., "4.97").
  /// - [planName] → Name of the subscription plan shown to the user (e.g., "Premium Plan").
  /// - [returnUrl] → Must match your app's deep link / app link configuration
  ///   (e.g., "com.yourapp.braintree://paypal").
  /// - [hasUserLocationConsent] → Whether the user has consented to location usage
  ///   (required for PayPal fraud detection compliance).
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → Payment method nonce (billing agreement token).
  ///     - `email` → PayPal account email (if available).
  ///     - `payerId` → PayPal payer ID.
  ///     - `deviceData` → Fraud detection device data (if collected).
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the flow.
  ///
  /// ⚠️ IMPORTANT:
  /// - You MUST send the returned nonce to your backend.
  /// - Your backend must:
  ///     1. Create a payment method using the nonce.
  ///     2. Store the payment method token.
  ///     3. Charge the user on a recurring basis (e.g., monthly).
  ///
  /// ⚠️ PayPal does NOT automatically handle subscriptions in this flow.
  /// You are responsible for implementing:
  /// - Subscription status (active/canceled)
  /// - Billing schedule
  /// - Retry logic for failed payments
  ///
  /// ⚠️ The return URL must match your AndroidManifest or iOS URL scheme configuration.
  static Future<Map<String, dynamic>?> startPayPalSubscription({
    required String authorization,
    required String returnUrl,
    required String amount,
    required String planName,
    bool hasUserLocationConsent = false,
  }) async {
    try {
      final result = await _kChannel.invokeMethod('startPayPalRecurring', {
        'authorization': authorization,
        'returnUrl': returnUrl,
        'amount': amount,
        'planName': planName,
        'hasUserLocationConsent': hasUserLocationConsent,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }
    return null;
  }
}).hasMatch(country))) {
      return {'error': 'allowedShippingCountries must contain ISO 3166-1 alpha-2 country codes'};
    }

    try {
      final result = await _kChannel.invokeMethod('startGooglePay', {
        'tokenizationKey': tokenizationKey,
        'amount': amount,
        'currencyCode': currencyCode,
        'googleMerchantName': merchantName,
        'environment': environment,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }

    return null;
  }

  /// Starts a PayPal checkout flow using the native Braintree SDK.
  ///
  /// The [authorization] must be either a client token or tokenization key.
  ///
  /// Parameters:
  /// - [amount] → Payment amount as a string (e.g., "12.34").
  /// - [currencyCode] → ISO currency code (default: "USD").
  /// - [returnUrl] → Must match your application's URL scheme
  ///   (e.g., "com.yourapp.braintree://paypal").
  /// - [hasUserLocationConsent] → Whether the user has consented to location usage.
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → The PayPal payment method nonce.
  ///     - `email` → The PayPal account email (if available).
  ///     - `payerId` → The PayPal payer ID.
  ///     - `deviceData` → Fraud detection device data (if collected).
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the PayPal flow.
  ///
  /// ⚠️ The return URL must match your AndroidManifest or iOS URL scheme configuration.
  /// ⚠️ Always verify the nonce on your backend before completing a transaction.

  static Future<Map<String, dynamic>?> startPayPal({
    required String authorization,
    required String amount,
    String currencyCode = "USD", // Default if not provided
    required String returnUrl,
    bool hasUserLocationConsent = false,
  }) async {
    if (_validateRequired('authorization', authorization) != null || _validateRequired('amount', amount) != null || _validateRequired('returnUrl', returnUrl) != null) {
      return {'error': 'authorization, amount and returnUrl must not be empty'};
    }

    try {
      final result = await _kChannel.invokeMethod('startPayPal', {
        'authorization': authorization,
        'amount': amount,
        'currencyCode': currencyCode,
        'returnUrl': returnUrl,
        'hasUserLocationConsent': hasUserLocationConsent,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }
    return null;
  }

  /// Starts a PayPal recurring (subscription) flow using the native Braintree SDK.
  ///
  /// This flow creates a **billing agreement** with the user's PayPal account,
  /// allowing your backend to charge the user in the future without requiring
  /// them to re-authenticate.
  ///
  /// ⚠️ This method does NOT charge the user immediately.
  /// It only returns a payment method nonce that must be sent to your backend
  /// to create a payment method and perform recurring billing.
  ///
  /// Parameters:
  /// - [authorization] → A client token or tokenization key from your backend.
  /// - [amount] → Subscription amount as a string (e.g., "4.97").
  /// - [planName] → Name of the subscription plan shown to the user (e.g., "Premium Plan").
  /// - [returnUrl] → Must match your app's deep link / app link configuration
  ///   (e.g., "com.yourapp.braintree://paypal").
  /// - [hasUserLocationConsent] → Whether the user has consented to location usage
  ///   (required for PayPal fraud detection compliance).
  ///
  /// Returns:
  /// - A `Map<String, dynamic>` containing:
  ///     - `nonce` → Payment method nonce (billing agreement token).
  ///     - `email` → PayPal account email (if available).
  ///     - `payerId` → PayPal payer ID.
  ///     - `deviceData` → Fraud detection device data (if collected).
  /// - A map containing `error` if a platform error occurs.
  /// - `null` if the user cancels the flow.
  ///
  /// ⚠️ IMPORTANT:
  /// - You MUST send the returned nonce to your backend.
  /// - Your backend must:
  ///     1. Create a payment method using the nonce.
  ///     2. Store the payment method token.
  ///     3. Charge the user on a recurring basis (e.g., monthly).
  ///
  /// ⚠️ PayPal does NOT automatically handle subscriptions in this flow.
  /// You are responsible for implementing:
  /// - Subscription status (active/canceled)
  /// - Billing schedule
  /// - Retry logic for failed payments
  ///
  /// ⚠️ The return URL must match your AndroidManifest or iOS URL scheme configuration.
  static Future<Map<String, dynamic>?> startPayPalSubscription({
    required String authorization,
    required String returnUrl,
    required String amount,
    required String planName,
    bool hasUserLocationConsent = false,
  }) async {
    try {
      final result = await _kChannel.invokeMethod('startPayPalRecurring', {
        'authorization': authorization,
        'returnUrl': returnUrl,
        'amount': amount,
        'planName': planName,
        'hasUserLocationConsent': hasUserLocationConsent,
      });

      if (result != null && result is Map) {
        return Map<String, dynamic>.from(result);
      }
    } on PlatformException catch (e) {
      return {'error': e.message};
    }
    return null;
  }
}