import Photos
import UIKit

/// Grid cell displaying a single media thumbnail, optional video duration pill,
/// and interactive top-right circular selection badge.
internal final class MediaThumbnailCell: UICollectionViewCell {
    static let reuseId = "XueHuaMediaThumbnailCell"

    private let imageView = UIImageView()
    private let durationLabel = UILabel()
    private let badgeHitButton = UIButton(type: .custom)
    private let badgeCircle = UIView()
    private let badgeLabel = UILabel()
    private let badgeCheckIcon = UIImageView()

    private weak var activeImageManager: PHImageManager?
    private var requestId: PHImageRequestID = PHInvalidImageRequestID
    private var assetId: String = ""
    private var onBadgeTap: (() -> Void)?

    override init(frame: CGRect) {
        super.init(frame: frame)
        contentView.backgroundColor = UIColor.gray.withAlphaComponent(0.18)
        contentView.clipsToBounds = true

        imageView.contentMode = .scaleAspectFill
        imageView.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(imageView)

        durationLabel.font = .systemFont(ofSize: 11, weight: .medium)
        durationLabel.textColor = .white
        durationLabel.backgroundColor = UIColor.black.withAlphaComponent(0.55)
        durationLabel.layer.cornerRadius = 5
        durationLabel.clipsToBounds = true
        durationLabel.isHidden = true
        durationLabel.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(durationLabel)

        badgeHitButton.translatesAutoresizingMaskIntoConstraints = false
        badgeHitButton.addTarget(self, action: #selector(handleBadgeTap), for: .touchUpInside)
        contentView.addSubview(badgeHitButton)

        badgeCircle.layer.cornerRadius = 12
        badgeCircle.clipsToBounds = true
        badgeCircle.isUserInteractionEnabled = false
        badgeCircle.translatesAutoresizingMaskIntoConstraints = false
        badgeHitButton.addSubview(badgeCircle)

        badgeLabel.font = .systemFont(ofSize: 12, weight: .bold)
        badgeLabel.textAlignment = .center
        badgeLabel.translatesAutoresizingMaskIntoConstraints = false
        badgeCircle.addSubview(badgeLabel)

        badgeCheckIcon.image = UIImage(
            systemName: "checkmark",
            withConfiguration: UIImage.SymbolConfiguration(pointSize: 12, weight: .bold)
        )
        badgeCheckIcon.contentMode = .scaleAspectFit
        badgeCheckIcon.isHidden = true
        badgeCheckIcon.translatesAutoresizingMaskIntoConstraints = false
        badgeCircle.addSubview(badgeCheckIcon)

        NSLayoutConstraint.activate([
            imageView.topAnchor.constraint(equalTo: contentView.topAnchor),
            imageView.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
            imageView.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),

            durationLabel.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 5),
            durationLabel.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -5),

            badgeHitButton.topAnchor.constraint(equalTo: contentView.topAnchor),
            badgeHitButton.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
            badgeHitButton.widthAnchor.constraint(equalToConstant: 40),
            badgeHitButton.heightAnchor.constraint(equalToConstant: 40),

            badgeCircle.topAnchor.constraint(equalTo: badgeHitButton.topAnchor, constant: 6),
            badgeCircle.trailingAnchor.constraint(equalTo: badgeHitButton.trailingAnchor, constant: -6),
            badgeCircle.widthAnchor.constraint(equalToConstant: 24),
            badgeCircle.heightAnchor.constraint(equalToConstant: 24),

            badgeLabel.centerXAnchor.constraint(equalTo: badgeCircle.centerXAnchor),
            badgeLabel.centerYAnchor.constraint(equalTo: badgeCircle.centerYAnchor),

            badgeCheckIcon.centerXAnchor.constraint(equalTo: badgeCircle.centerXAnchor),
            badgeCheckIcon.centerYAnchor.constraint(equalTo: badgeCircle.centerYAnchor),
            badgeCheckIcon.widthAnchor.constraint(equalToConstant: 14),
            badgeCheckIcon.heightAnchor.constraint(equalToConstant: 14),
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
        durationLabel.isHidden = true
        onBadgeTap = nil
    }

    func configure(
        asset: PHAsset,
        repository: PhotoLibraryRepository,
        theme: CustomMediaPickerTheme,
        multiple: Bool,
        selectionIndex: Int?,
        isDisabled: Bool,
        onBadgeTap: @escaping () -> Void
    ) {
        cancelPendingRequest()
        let targetId = asset.localIdentifier
        assetId = targetId
        activeImageManager = repository.imageManager
        self.onBadgeTap = onBadgeTap

        let scale = UIScreen.main.scale
        let side = max(contentView.bounds.width, 120) * scale
        requestId = repository.requestThumbnail(
            for: asset,
            targetSize: CGSize(width: side, height: side)
        ) { [weak self] img in
            DispatchQueue.main.async {
                if self?.assetId == targetId, let img = img {
                    self?.imageView.image = img
                }
            }
        }

        if asset.mediaType == .video {
            durationLabel.text = " \(PhotoLibraryRepository.formatDuration(asset.duration)) "
            durationLabel.isHidden = false
        } else {
            durationLabel.isHidden = true
        }

        updateBadge(theme: theme, multiple: multiple, selectionIndex: selectionIndex, isDisabled: isDisabled)
    }

    func updateBadge(
        theme: CustomMediaPickerTheme,
        multiple: Bool,
        selectionIndex: Int?,
        isDisabled: Bool
    ) {
        imageView.alpha = isDisabled ? 0.38 : 1.0
        badgeCircle.alpha = isDisabled ? 0.45 : 1.0
        if let selIdx = selectionIndex {
            badgeCircle.backgroundColor = theme.primaryColor
            badgeCircle.layer.borderWidth = 0
            if multiple {
                badgeCheckIcon.isHidden = true
                badgeLabel.isHidden = false
                badgeLabel.text = "\(selIdx + 1)"
                badgeLabel.textColor = theme.onPrimaryColor
            } else {
                badgeLabel.isHidden = true
                badgeCheckIcon.isHidden = false
                badgeCheckIcon.tintColor = theme.onPrimaryColor
            }
        } else {
            badgeLabel.isHidden = true
            badgeCheckIcon.isHidden = true
            badgeCircle.backgroundColor = theme.unselectedBadgeFillColor
            badgeCircle.layer.borderWidth = 1.8
            badgeCircle.layer.borderColor = theme.unselectedBadgeBorderColor.cgColor
        }
    }

    @objc private func handleBadgeTap() {
        onBadgeTap?()
    }
}
