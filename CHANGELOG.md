## 0.1.12 (unreleased)

### Added

* Added opt-in native shipping address collection for Google Pay (Android), Apple Pay (iOS), and PayPal Checkout (Android and iOS).
* Added a normalized `shippingAddress` response map, including nullable contact and postal fields.
* Added Google Pay allowed-country and shipping-phone requirements.
* Preserved existing payment behavior by keeping shipping address collection disabled by default.

### Notes

* Card and Venmo do not expose an equivalent native shipping-address picker.
* Shipping address validation, shipping rates, taxes, and final transaction amounts must be verified server-side.

## 0.1.11

### Changed

* Updated Android Gradle configuration for compatibility with newer Flutter versions.
* Updated Android Gradle Plugin and Gradle wrapper versions in the example app.
* Updated the example app's Android build configuration to support the latest Flutter tooling.
* Improved compatibility with newer Android build tools and Gradle versions.

### Fixed

* Corrected Android library Gradle configuration by moving `compileSdk` to the appropriate configuration level.

## 0.1.10

### Fixed

* Reverted native braintree androidx core dependency to 1.17.0 (because 1.19.0 was breaking on Android 17)

## 0.1.9

### Changed

* Updated native braintree android dependencies to 5.35.0
* Updated native braintree ios dependencies to 7.14.0

## 0.1.8

### Changed

* Migrated iOS plugin integration to Swift Package Manager (SPM).
* Added Swift Package Manager support for the iOS plugin.
* Retained CocoaPods support for compatibility with older Flutter projects.
* Unified the iOS native implementation so both Swift Package Manager and CocoaPods use the same source files.

### Fixed

* Prevented the iOS SPM and CocoaPods implementations from diverging by using a single shared native Swift implementation.

## 0.1.7

### Changed

* Migrated iOS app lifecycle handling to the UISceneDelegate architecture.
* Updated native Android and iOS dependencies to their latest supported versions.
* Improved compatibility with newer iOS and Android platform requirements.

## 0.1.6

### Added

* Added support for passing optional billing and customer information directly to `startCardPayment()`.
* Added support for additional 3D Secure billing fields:

    * Billing first name
    * Billing last name
    * Billing address
    * Billing city
    * Billing ZIP/postal code
    * Billing country code (ISO 3166-1 alpha-2)
    * Billing phone number
    * Email address

### Changed

* Unified the Android and iOS card payment implementations for feature parity.
* Updated Android and iOS 3D Secure flows to use the same request structure and billing information.
* Simplified the Flutter API by allowing billing information to be passed directly through `startCardPayment()`.
* Improved API documentation for card payments and 3D Secure.
* Deprecated `startCardPaymentWithBilling()`. Use `startCardPayment()` instead. The deprecated method will be removed in the next major release.

### Fixed

* Improved Android 3D Secure handling and authentication flow.
* Improved iOS 3D Secure request construction to better match the Android implementation.
* Fixed several inconsistencies between Android and iOS card payment responses.

## 0.1.5

- Updated android side Braintree dependencies
- Updated code for Venmo on both sides android and ios + added universal link support

## 0.1.4

- Resolved an issue in example app on ios side and updated readme file
- Made 3D Secure optional, now you can pass true/false to enable/disable 3D Secure for card payment
- Now you can force 3DS challenge even if authentication is set to frictionless from backend

## 0.1.3

- Improved stability for ios devices
- Resolved an issue in AppDelegate.swift which made it impossible to run the example app on iOS

## 0.1.2

- Improved stability
- Resolved some edge cases in card payment and venmo payment

## 0.1.1

- Improve README documentation
- Add platform support table
- Minor documentation improvements

## 0.1.0

- Initial release
- Credit Card (with 3DS and billing)
- PayPal
- Google Pay (Android)
- Apple Pay (iOS)
- Venmo
- Device Data collection