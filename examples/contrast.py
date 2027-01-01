# Stretch the central 98% of the luminance histogram.
total = sum(hist)
def percentile(n):
    count = 0
    for i in range(256):
        count += hist[i]
        if count > n:
            return i
    return 255
low = percentile(total // 100)
high = percentile(total - 1 - total // 100)
print("rgb")
for i in range(256):
    v = i if high <= low else min(255, max(0, (i-low)*255//(high-low)))
    print(v, v, v)
