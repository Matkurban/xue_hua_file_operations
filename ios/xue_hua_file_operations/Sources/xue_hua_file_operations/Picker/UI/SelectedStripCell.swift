import Photos
import UIKit

/// Horizontal thumbnail cell in the bottom selected-items strip.
internal final class SelectedStripCell: UICollectionViewCell {
    static let reuseId = "XueHuaSelectedStripCell"

    private let imageView = UIImageView()
    private weak var activeImageManager: PHImageManager?
    private var requestId: PHImageRequestID = PHInvalidImageRequestID
    private(set) var assetId = ""

    override init(frame: CGRect) {
        super.init(frame: frame)
        contentView.layer.cornerRadius = 9
        contentView.clipsToBounds = true

        imageView.contentMode = .scaleAspectFill
        imageView.layer.cornerRadius = 7
        imageView.clipsToBounds = true
        imageView.backgroundColor = UIColor.white.withAlphaComponent(0.12)
        imageView.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(imageView)

        NSLayoutConstraint.activate([
            imageView.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 2),
            imageView.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 2),
            imageView.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -2),
            imageView.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -2),
        ])
    }

    @available(*, unavailable)
    required init?(coder _: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    private func cancelPendingRequest() {
        if requestId != PHInvalidImageRequestID {
            activeImageManager?.cancelImageRequest(requestId)
            requestId = PHInvalidImageRequestID
        }
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        cancelPendingRequest()
        assetId = ""
        imageView.image = nil
    }

    func updateHighlight(isCurrent: Bool, accentColor: UIColor) {
        contentView.layer.borderWidth = isCurrent ? 2.2 : 0
        contentView.layer.borderColor = isCurrent ? accentColor.cgColor : UIColor.clear.cgColor
    }

    func configure(
        asset: PHAsset,
        repository: PhotoLibraryRepository,
        isCurrent: Bool,
        accentColor: UIColor
    ) {
        updateHighlight(isCurrent: isCurrent, accentColor: accentColor)
        guard assetId != asset.localIdentifier else { return }
        cancelPendingRequest()
        let targetId = asset.localIdentifier
        assetId = targetId
        activeImageManager = repository.imageManager
        imageView.image = nil
        requestId = repository.requestThumbnail(
            for: asset,
            targetSize: CGSize(width: 120, height: 120)
        ) { [weak self] img in
            DispatchQueue.main.async {
                if self?.assetId == targetId, let img = img {
                    self?.imageView.image = img
                }
            }
        }
    }
}
