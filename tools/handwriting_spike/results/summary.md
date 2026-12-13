# P0.13 handwriting benchmark summary

## IAM-line, English handwriting (Teklia/IAM-line, MIT card)

| Engine | Run | Samples | Mean CER | Median CER | WER | Exact | Confidence | Mean latency |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Tesseract control | `eng_fast_psm7` | 20 | 30.3% | 34.3% | 32.2% | 0.0% | 56% | 108 ms |
| Tesseract control | `eng_fast_psm13` | 20 | 26.3% | 24.3% | 27.8% | 0.0% | 56% | 103 ms |
| TrOCR | `trocr_small_handwritten_q8` | 20 | 24.9% | 23.0% | 25.9% | 5.0% | - | 2075 ms |

## BHSD, Burmese handwriting, sentence NAT_01 across 20 writers (CC BY 4.0)

| Engine | Run | Samples | Mean CER | Median CER | WER | Exact | Confidence | Mean latency |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| Tesseract mya control | `mya_fast_psm7` | 20 | 70.9% | 75.6% | 70.9% | 0.0% | 28% | 155 ms |
| Tesseract mya control | `mya_fast_psm13` | 20 | 80.6% | 92.7% | 79.1% | 0.0% | 31% | 138 ms |
