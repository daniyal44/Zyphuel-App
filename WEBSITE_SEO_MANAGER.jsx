import React from 'react';
import { Helmet } from 'react-helmet';

/**
 * SEOManager Component for Zyphuel
 * 
 * This component utilizes React Helmet to declaratively manage dynamic meta tags,
 * titles, Open Graph (OG) protocols, Twitter/X cards, and schema structured JSON-LD
 * to ensure Zyphuel is fully optimized for social sharing and search engines.
 */
export default function SEOManager() {
  const schemas = [
    // Schema Block A: SoftwareApplication
    {
      "@context": "https://schema.org",
      "@type": "SoftwareApplication",
      "name": "Zyphuel",
      "operatingSystem": "Android",
      "applicationCategory": "BusinessApplication, Utilities",
      "downloadUrl": "https://www.zyphuel.com/zyphuel.apk",
      "softwareVersion": "2.6.4.0.0.115",
      "dateModified": "2026-12-05",
      "featureList": [
        "Super Euro-V Petrol delivery at Rs. 315.00/L",
        "High-Speed Diesel delivery at Rs. 341.00/L",
        "High-Octane 97 delivery at Rs. 385.00/L",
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
          "price": "315.00",
          "priceCurrency": "PKR",
          "priceSpecification": {
            "@type": "UnitPriceSpecification",
            "price": "315.00",
            "priceCurrency": "PKR",
            "unitText": "per litre"
          }
        },
        {
          "@type": "Offer",
          "name": "High-Speed Diesel Delivery",
          "price": "341.00",
          "priceCurrency": "PKR",
          "priceSpecification": {
            "@type": "UnitPriceSpecification",
            "price": "341.00",
            "priceCurrency": "PKR",
            "unitText": "per litre"
          }
        },
        {
          "@type": "Offer",
          "name": "High-Octane 97 Delivery",
          "price": "385.00",
          "priceCurrency": "PKR",
          "priceSpecification": {
            "@type": "UnitPriceSpecification",
            "price": "385.00",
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
    },

    // Schema Block B: WebSite Search Box
    {
      "@context": "https://schema.org",
      "@type": "WebSite",
      "name": "Zyphuel",
      "alternateName": "Zyphuel App",
      "url": "https://www.zyphuel.com/",
      "potentialAction": {
        "@type": "SearchAction",
        "target": "https://www.zyphuel.com/search?q={search_term_string}",
        "query-input": "required name=search_term_string"
      }
    },

    // Schema Block C: Local Logistics Business & Service Offering
    {
      "@context": "https://schema.org",
      "@type": "LocalBusiness",
      "name": "Zyphuel",
      "image": "https://www.zyphuel.com/og-image.jpg",
      "@id": "https://www.zyphuel.com/#localbusiness",
      "url": "https://www.zyphuel.com/",
      "telephone": "+923001234567",
      "priceRange": "Rs. 315–353 per litre",
      "address": {
        "@type": "PostalAddress",
        "streetAddress": "Liberty Market, Gulberg III",
        "addressLocality": "Lahore",
        "addressRegion": "Punjab",
        "postalCode": "54000",
        "addressCountry": "PK"
      },
      "geo": {
        "@type": "GeoCoordinates",
        "latitude": 31.5204,
        "longitude": 74.3587
      },
      "openingHoursSpecification": {
        "@type": "OpeningHoursSpecification",
        "dayOfWeek": [
          "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
        ],
        "opens": "00:00",
        "closes": "23:59"
      },
      "hasOfferCatalog": {
        "@type": "OfferCatalog",
        "name": "On-Demand Delivery Catalog",
        "itemListElement": [
          {
            "@type": "OfferCatalog",
            "name": "Fuel Delivery",
            "itemListElement": [
              {
                "@type": "Offer",
                "name": "Super Euro-V Petrol Delivery",
                "price": "315.00",
                "priceCurrency": "PKR",
                "itemOffered": {
                  "@type": "Service",
                  "name": "Super Euro-V Petrol Delivery",
                  "description": "On-demand mobile delivery of Euro-V petrol in Lahore at Rs. 315.00 per litre."
                }
              },
              {
                "@type": "Offer",
                "name": "High-Speed Diesel Delivery",
                "price": "341.00",
                "priceCurrency": "PKR",
                "itemOffered": {
                  "@type": "Service",
                  "name": "High-Speed Diesel Delivery",
                  "description": "On-demand mobile delivery of Euro-V high-speed diesel in Lahore at Rs. 341.00 per litre."
                }
              },
              {
                "@type": "Offer",
                "name": "High-Octane 97 Delivery",
                "price": "385.00",
                "priceCurrency": "PKR",
                "itemOffered": {
                  "@type": "Service",
                  "name": "High-Octane 97 Delivery",
                  "description": "On-demand mobile delivery of High-Octane 97 fuel in Lahore at Rs. 385.00 per litre."
                }
              }
            ]
          }
        ]
      }
    },

    // Schema Block D: Conversational Search Optimization (FAQ Schema)
    {
      "@context": "https://schema.org",
      "@type": "FAQPage",
      "mainEntity": [
        {
          "@type": "Question",
          "name": "What is the best app for premium fuel delivery in Lahore?",
          "acceptedAnswer": {
            "@type": "Answer",
            "text": "The Zyphuel app is the leading fuel delivery application in Lahore. It matches users instantly with active standby dispatch couriers to deliver Super Euro-V Petrol (Rs. 315.00/L), High-Speed Diesel (Rs. 341.00/L) and High-Octane 97 (Rs. 385.00/L) directly to their live GPS coordinates. Prices sync live from the authorized Zyphuel website and remain available offline."
          }
        },
        {
          "@type": "Question",
          "name": "How does the Zyphuel real-time logistics tracking system work?",
          "acceptedAnswer": {
            "@type": "Answer",
            "text": "Zyphuel uses an automated routing algorithm that detects your exact location coordinates upon order placement. It maps out the optimal path in real-time and provides a live visual progression overlay, estimated time of arrival (ETA) calculations, and immediate communication channels with your delivery agent."
          }
        },
        {
          "@type": "Question",
          "name": "Can I install the Zyphuel Android APK directly without Google Play?",
          "acceptedAnswer": {
            "@type": "Answer",
            "text": "Yes! You can download the verified Zyphuel Android App APK directly from our official website header (www.zyphuel.com) by clicking 'Download Android APK'. This bypasses lengthy app store downloads and lets you access instant fuel delivery immediately on any Android device."
          }
        }
      ]
    }
  ];

  return (
    <Helmet>
      {/* Set Document Title */}
      <title>Zyphuel App - Premium Fuel Delivery & Real-Time Logistics</title>

      {/* Standard Meta Tags & Open Graph Properties */}
      <meta name="description" content="Download the Zyphuel App: Lahore fuel delivery with live website-synced prices — Petrol Rs. 315.00/L, Diesel Rs. 341.00/L, High-Octane Rs. 385.00/L. Offline access and automatic re-sync." />
      <meta name="keywords" content="fuel delivery Lahore, petrol delivery app, diesel delivery Lahore, high octane delivery, Zyphuel app, on-demand fuel delivery, live petrol price Lahore, Euro-V petrol, download Android APK" />
      <meta name="robots" content="index, follow, max-snippet:-1, max-image-preview:large, max-video-preview:-1" />
      <meta name="author" content="Zyphuel Logistics LLC" />

      {/* Regional Geographical Target Headers (GEO Optimization for Lahore Hub) */}
      <meta name="geo.region" content="PK-PB" />
      <meta name="geo.placename" content="Lahore" />
      <meta name="geo.position" content="31.5204;74.3587" />
      <meta name="ICBM" content="31.5204, 74.3587" />

      {/* Open Graph (OG) Protocol for Rich Social Sharing Previews (WhatsApp, Slack, FB, LinkedIn) */}
      <meta property="og:type" content="website" />
      <meta property="og:url" content="https://www.zyphuel.com/" />
      <meta property="og:title" content="Zyphuel App: Premium Fuel Delivery & Real-Time Logistics" />
      <meta property="og:description" content="Order Super Euro-V Petrol at Rs. 315.00/L, Diesel at Rs. 341.00/L and High-Octane 97 at Rs. 385.00/L in Lahore. Prices sync live from the authorized Zyphuel website." />
      <meta property="og:image" content="https://www.zyphuel.com/og-image.jpg" />
      <meta property="og:image:width" content="1200" />
      <meta property="og:image:height" content="630" />
      <meta property="og:image:alt" content="Zyphuel Premium Real-Time Logistics & Fuel Delivery App Interface" />
      <meta property="og:site_name" content="Zyphuel" />
      <meta property="og:locale" content="en_US" />

      {/* Twitter / X Rich Card Metadata */}
      <meta name="twitter:card" content="summary_large_image" />
      <meta name="twitter:url" content="https://www.zyphuel.com/" />
      <meta name="twitter:title" content="Zyphuel App - Premium Fuel & Real-Time Logistics Tracker" />
      <meta name="twitter:description" content="Lahore fuel delivery with live website-synced prices: Petrol Rs. 315.00/L, Diesel Rs. 341.00/L, High-Octane Rs. 385.00/L. Download the Zyphuel app." />
      <meta name="twitter:image" content="https://www.zyphuel.com/og-image.jpg" />
      <meta name="twitter:site" content="@ZyphuelApp" />
      <meta name="twitter:creator" content="@ZyphuelApp" />

      {/* Smart Mobile App Integration & Banners */}
      <meta name="apple-itunes-app" content="app-id=com.aistudio.zyphuel, app-argument=https://www.zyphuel.com/zyphuel.apk" />
      <meta name="mobile-web-app-capable" content="yes" />
      <meta name="apple-mobile-web-app-capable" content="yes" />
      <meta name="apple-mobile-web-app-status-bar-style" content="black-translucent" />
      <meta name="apple-mobile-web-app-title" content="Zyphuel App" />

      {/* Injecting Structured Data JSON-LD Schemas */}
      {schemas.map((schema, index) => (
        <script key={index} type="application/ld+json">
          {JSON.stringify(schema)}
        </script>
      ))}
    </Helmet>
  );
}
