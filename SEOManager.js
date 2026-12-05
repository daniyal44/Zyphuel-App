import React from 'react';
import { Helmet } from 'react-helmet';

/**
 * SEOManager Component for Zyphuel (React JS)
 * 
 * Programmatically injects high-priority SEO, AEO, and GEO Meta tags,
 * Open Graph (OG) social tags, Twitter/X cards, and JSON-LD SoftwareApplication schema
 * for the Zyphuel delivery platform using React Helmet.
 */
export default function SEOManager() {
  const softwareSchema = {
    "@context": "https://schema.org",
    "@type": "SoftwareApplication",
    "name": "Zyphuel",
    "operatingSystem": "Android",
    "applicationCategory": "BusinessApplication, Utilities",
    "downloadUrl": "https://www.zyphuel.com/zyphuel.apk",
    "softwareVersion": "2.6.4.0.0.115",
    "dateModified": "2026-12-05",
    "featureList": [
      "Super Euro-V Petrol delivery at Rs. 317.00/L",
      "High-Speed Diesel delivery at Rs. 336.00/L",
      "High-Octane 97 delivery at Rs. 350.00/L",
      "Live website-synced fuel prices with offline cache",
      "Automatic price re-sync when connectivity returns",
      "One-tap standby rider automated routing system"
    ],
    "screenshot": "https://www.zyphuel.com/screenshot-dashboard.jpg",
    "offers": [
      {
        "@type": "Offer",
        "name": "Zyphuel App Download",
        "price": "0.00",
        "priceCurrency": "PKR",
        "availability": "https://schema.org/InStock"
      },
      {
        "@type": "Offer",
        "name": "Super Euro-V Petrol Delivery",
        "price": "317.00",
        "priceCurrency": "PKR",
        "priceSpecification": {
          "@type": "UnitPriceSpecification",
          "price": "317.00",
          "priceCurrency": "PKR",
          "unitText": "per litre"
        }
      },
      {
        "@type": "Offer",
        "name": "High-Speed Diesel Delivery",
        "price": "336.00",
        "priceCurrency": "PKR",
        "priceSpecification": {
          "@type": "UnitPriceSpecification",
          "price": "336.00",
          "priceCurrency": "PKR",
          "unitText": "per litre"
        }
      },
      {
        "@type": "Offer",
        "name": "High-Octane 97 Delivery",
        "price": "350.00",
        "priceCurrency": "PKR",
        "priceSpecification": {
          "@type": "UnitPriceSpecification",
          "price": "350.00",
          "priceCurrency": "PKR",
          "unitText": "per litre"
        }
      }
    ],
    "aggregateRating": {
      "@type": "AggregateRating",
      "ratingValue": "4.9",
      "ratingCount": "1040",
      "bestRating": "5",
      "worstRating": "1"
    },
    "publisher": {
      "@type": "Organization",
      "name": "Zyphuel Logistics",
      "logo": "https://www.zyphuel.com/logo-vector.png",
      "url": "https://www.zyphuel.com/"
    }
  };

  return (
    <Helmet>
      {/* Set Document Title */}
      <title>Zyphuel App - Premium Fuel Delivery & Real-Time Logistics</title>

      {/* Standard Meta Tags & Open Graph Properties */}
      <meta name="description" content="Download the Zyphuel App: Lahore fuel delivery with live website-synced prices — Petrol Rs. 317.00/L, Diesel Rs. 336.00/L, High-Octane Rs. 350.00/L. Offline access and automatic re-sync." />
      <meta name="keywords" content="fuel delivery Lahore, petrol delivery app, diesel delivery Lahore, high octane delivery, Zyphuel app, on-demand fuel delivery, live petrol price Lahore, Euro-V petrol, download Android APK" />
      <meta name="robots" content="index, follow, max-snippet:-1, max-image-preview:large, max-video-preview:-1" />
      <meta name="author" content="Zyphuel Logistics LLC" />
      
      {/* Geo-Targeting Metadata */}
      <meta name="geo.region" content="PK-PB" />
      <meta name="geo.placename" content="Lahore" />
      <meta name="geo.position" content="31.5204;74.3587" />
      <meta name="ICBM" content="31.5204, 74.3587" />

      {/* Open Graph / Facebook Cards */}
      <meta property="og:type" content="website" />
      <meta property="og:url" content="https://www.zyphuel.com/" />
      <meta property="og:title" content="Zyphuel App: Premium Fuel Delivery & Real-Time Logistics" />
      <meta property="og:description" content="Order Super Euro-V Petrol at Rs. 317.00/L, Diesel at Rs. 336.00/L and High-Octane 97 at Rs. 350.00/L in Lahore. Prices sync live from the authorized Zyphuel website." />
      <meta property="og:image" content="https://www.zyphuel.com/og-image.jpg" />
      <meta property="og:site_name" content="Zyphuel" />
      <meta property="og:locale" content="en_US" />

      {/* Twitter / X Cards */}
      <meta name="twitter:card" content="summary_large_image" />
      <meta name="twitter:url" content="https://www.zyphuel.com/" />
      <meta name="twitter:title" content="Zyphuel App - Premium Fuel & Real-Time Logistics Tracker" />
      <meta name="twitter:description" content="Lahore fuel delivery with live website-synced prices: Petrol Rs. 317.00/L, Diesel Rs. 336.00/L, High-Octane Rs. 350.00/L. Download the Zyphuel app." />
      <meta name="twitter:image" content="https://www.zyphuel.com/og-image.jpg" />
      <meta name="twitter:site" content="@ZyphuelApp" />

      {/* Structured Data JSON-LD (SoftwareApplication) */}
      <script type="application/ld+json">
        {JSON.stringify(softwareSchema)}
      </script>
    </Helmet>
  );
}
