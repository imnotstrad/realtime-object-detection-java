# Reference photos

Drop 2–4 clear photos per product here, one folder per product:

```text
refs/realme-narzo-70x/*.jpg
refs/wesley-spartan-45l/*.jpg
```

These photos are **not committed** because they are third-party product images.
The product names and COCO classes they map to are defined in `ProductMatcher.load(...)`.

Matching is feature-based (ORB + homography), so photos of the same product from
different angles help. If a product does not match, the generic COCO label is shown.
